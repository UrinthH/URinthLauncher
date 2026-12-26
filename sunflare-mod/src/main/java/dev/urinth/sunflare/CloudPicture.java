package dev.urinth.sunflare;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The picture of the clouds as a game texture. A background thread ("urinth-clouds") works the picture out a few times a second
 * ({@link CloudDome.Baker}); the render thread copies nothing and waits for nothing: it asks for a new picture now and then, uploads a
 * finished one when the lock is free, and draws whatever picture it has (see {@link SkyLook#drawClouds}), sliding it with
 * {@link CloudDome#warp} so the wind and the player's own steps move the clouds smoothly between two pictures.
 *
 * <p>One error anywhere in here turns the realistic clouds off for good ({@link #failed}); the game's own clouds are used then.
 */
final class CloudPicture {
    private CloudPicture() {}

    /** Set when something went wrong for good: the game's own clouds are used instead. */
    static volatile boolean failed;

    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("urinth_sunflare", "cloud_dome");

    /** What the render thread wants the next picture to show. */
    private static final class Request {
        final double x;
        final double y;
        final double z;
        final double seconds;
        final int quality;
        final CloudDome.Look look;

        Request(double x, double y, double z, double seconds, int quality, CloudDome.Look look) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.seconds = seconds;
            this.quality = quality;
            this.look = look;
        }
    }

    /** Guards the image and the texture: the worker writes into the image, the render thread uploads it and gives it back. */
    private static final ReentrantLock LOCK = new ReentrantLock();
    private static final Object WAKE = new Object();
    private static volatile Request request;
    private static volatile long intervalMillis = CloudDome.minIntervalMillis(2);
    private static volatile boolean ready;
    private static volatile boolean fresh;

    // guarded by LOCK
    private static NativeImage image;
    private static DynamicTexture texture;
    private static int textureQuality;
    private static final double[] FRESH_STAMP = new double[4];

    // the render thread only
    private static final double[] STAMP = new double[4];
    private static long lastRequestNanos;
    private static Thread worker;

    /** True once a first picture is on the GPU. */
    static boolean ready() {
        return ready && !failed;
    }

    /** The eye position and the time ({@code x, y, z, seconds}) the picture in the texture was made for (render thread). */
    static double[] stamp() {
        return STAMP;
    }

    /** The GL id of the picture's texture (render thread; only after {@link #ready}). */
    static int textureId() {
        DynamicTexture t = texture;
        return t == null ? 0 : t.getId();
    }

    /**
     * Every frame the clouds are drawn: makes the texture for the quality, asks the worker for a new picture when it is time and takes
     * a finished one onto the GPU. Render thread.
     */
    static void service(double x, double y, double z, double seconds, int quality, long dayTime, int moonPhase, float rain, float thunder) {
        if (failed) return;
        try {
            ensureTexture(quality);
            startWorker();
            long now = System.nanoTime();
            if (now - lastRequestNanos >= intervalMillis * 1_000_000L) {
                lastRequestNanos = now;
                request = new Request(x, y, z, seconds, quality, CloudDome.Look.of(dayTime, moonPhase, rain, thunder));
                synchronized (WAKE) {
                    WAKE.notifyAll();
                }
            }
            upload();
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** The clouds are switched off: give the texture back (once). Render thread. */
    static void freeIfUnused() {
        if (texture == null) return;
        LOCK.lock();
        try {
            releaseLocked();
        } finally {
            LOCK.unlock();
        }
        ready = false;
    }

    private static void fail(Throwable t) {
        failed = true;
        ready = false;
        SunFlareMod.LOG.error("[SunFlare] the cloud picture could not be made, the game's own clouds are used", t);
    }

    /** Makes the texture when there is none or the quality changed (so the picture has another size). Render thread. */
    private static void ensureTexture(int quality) {
        if (texture != null && textureQuality == quality) return;
        int n = CloudDome.sizeOf(quality);
        LOCK.lock();
        try {
            releaseLocked();
            NativeImage made = new NativeImage(NativeImage.Format.RGBA, n, n, true);
            DynamicTexture tex = new DynamicTexture(made);
            tex.setFilter(true, false);
            Minecraft.getInstance().getTextureManager().register(ID, tex);
            image = made;
            texture = tex;
            textureQuality = quality;
            fresh = false;
        } finally {
            LOCK.unlock();
        }
    }

    private static void releaseLocked() {
        if (texture == null) return;
        try {
            Minecraft.getInstance().getTextureManager().release(ID);
        } catch (Throwable ignored) {
            // the texture manager closes the texture and its image; nothing more can be done here
        }
        texture = null;
        image = null;
        textureQuality = 0;
        fresh = false;
    }

    /** Puts a finished picture on the GPU when the worker is not writing one just now (it is tried again next frame). Render thread. */
    private static void upload() {
        if (!fresh) return;
        if (!LOCK.tryLock()) return;
        try {
            if (fresh && texture != null) {
                texture.upload();
                System.arraycopy(FRESH_STAMP, 0, STAMP, 0, 4);
                fresh = false;
                ready = true;
            }
        } finally {
            LOCK.unlock();
        }
    }

    // ---- the worker -----------------------------------------------------------------------------------------------------------

    private static void startWorker() {
        if (worker != null) return;
        Thread t = new Thread(CloudPicture::work, "urinth-clouds");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        worker = t;
        t.start();
    }

    private static void work() {
        try {
            CloudSampler sampler = new CloudSampler(CloudField.SIZE);
            sampler.load(CloudField.load());
            CloudDome.Baker baker = null;
            Request done = null;
            while (true) {
                Request r;
                synchronized (WAKE) {
                    while ((r = request) == null || r == done) WAKE.wait();
                }
                done = r;
                if (baker == null || baker.quality() != r.quality) baker = new CloudDome.Baker(r.quality);
                long started = System.nanoTime();
                baker.bake(r.x, r.y, r.z, r.seconds, r.look, sampler);
                double workMillis = (System.nanoTime() - started) / 1.0e6;
                intervalMillis = CloudDome.intervalMillis(r.quality, workMillis);
                handOver(baker, r);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** Writes the finished picture into the texture's image, unless the texture has been replaced meanwhile. */
    private static void handOver(CloudDome.Baker baker, Request r) {
        LOCK.lock();
        try {
            NativeImage target = image;
            int n = baker.size();
            if (target == null || texture == null || textureQuality != r.quality || target.getWidth() != n) return;
            int[] pixels = baker.pixels();
            for (int y = 0; y < n; y++) {
                int row = y * n;
                for (int x = 0; x < n; x++) target.setPixel(x, y, pixels[row + x]);
            }
            FRESH_STAMP[0] = r.x;
            FRESH_STAMP[1] = r.y;
            FRESH_STAMP[2] = r.z;
            FRESH_STAMP[3] = r.seconds;
            fresh = true;
        } finally {
            LOCK.unlock();
        }
    }
}

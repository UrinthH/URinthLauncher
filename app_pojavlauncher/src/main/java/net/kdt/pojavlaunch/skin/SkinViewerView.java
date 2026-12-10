package net.kdt.pojavlaunch.skin;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Shows a player skin as a 3D model that the user can turn by dragging, or a flat picture (the offline avatar) that
 * hovers and tilts. It is drawn by SkinRenderer on the CPU, a little larger than the view and scaled down for smooth
 * edges. It animates only while it is on screen, and drops to a cheaper picture if drawing turns out to be slow.
 */
public class SkinViewerView extends View {
    private static final long FRAME_MS = 14L;
    private static final float SPIN_DEGREES_PER_SECOND = 26f;
    private static final long RESUME_SPIN_MS = 2200L;
    private static final float START_YAW = 28f;
    private static final float START_PITCH = 8f;
    private static final float DRAG_YAW_PER_PIXEL = 0.6f;
    private static final float DRAG_PITCH_PER_PIXEL = 0.3f;

    private final SkinRenderer renderer = new SkinRenderer();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final Rect target = new Rect();

    private SkinModel model;
    private int[] texture;
    private int textureWidth;
    private int textureHeight;
    private boolean card;

    private boolean motion = true;
    private boolean paused;
    private boolean attached;
    private boolean stale = true;

    private float spinYaw;
    private float dragYaw;
    private float dragPitch;
    private boolean dragging;
    private float lastX;
    private float lastY;
    private long lastTouchEnd;
    private long lastTick;
    private long lastRender;
    private float clock;

    private int supersample = 2;
    private long minFrameMs = FRAME_MS;
    private float averageMs;
    private int rendered;
    private Bitmap bitmap;
    private int[] pixels;
    private float[] depth;

    public SkinViewerView(Context context) {
        super(context);
    }

    public SkinViewerView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public SkinViewerView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** Shows this skin as a 3D model. A null skin shows nothing. */
    public void showSkin(SkinTexture skin) {
        if (skin == null) {
            clear();
            return;
        }
        model = SkinModel.of(skin);
        texture = skin.pixels;
        textureWidth = skin.width;
        textureHeight = skin.height;
        card = false;
        resetView();
    }

    /** Shows a flat picture that floats and tilts, for an account that has no skin. A null picture shows nothing. */
    public void showPicture(Bitmap picture) {
        if (picture == null || picture.isRecycled()) {
            clear();
            return;
        }
        int width = picture.getWidth();
        int height = picture.getHeight();
        int[] copy = new int[width * height];
        picture.getPixels(copy, 0, width, 0, 0, width, height);
        model = SkinModel.card(width, height);
        texture = copy;
        textureWidth = width;
        textureHeight = height;
        card = true;
        resetView();
    }

    public void clear() {
        model = null;
        texture = null;
        invalidate();
    }

    /** Turns the idle motion (turning, swinging, hovering) on or off. Dragging always works. */
    public void setMotionEnabled(boolean enabled) {
        if (motion == enabled) return;
        motion = enabled;
        stale = true;
        lastTick = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Stops drawing while another screen covers the home page. */
    public void setPaused(boolean paused) {
        if (this.paused == paused) return;
        this.paused = paused;
        if (!paused) {
            lastTick = SystemClock.uptimeMillis();
            stale = true;
            invalidate();
        }
    }

    private void resetView() {
        spinYaw = 0f;
        dragYaw = 0f;
        dragPitch = 0f;
        stale = true;
        lastTick = SystemClock.uptimeMillis();
        invalidate();
    }

    private boolean isAnimating() {
        return motion && model != null && attached && !paused && isShown() && getWindowVisibility() == VISIBLE;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        lastTick = SystemClock.uptimeMillis();
        stale = true;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        releaseBuffers();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            lastTick = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        releaseBuffers();
        stale = true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (model == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                lastX = event.getX();
                lastY = event.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                dragYaw += (event.getX() - lastX) * DRAG_YAW_PER_PIXEL;
                dragPitch -= (event.getY() - lastY) * DRAG_PITCH_PER_PIXEL;
                dragPitch = Math.max(-20f, Math.min(35f, dragPitch));
                if (card) dragYaw = Math.max(-50f, Math.min(50f, dragYaw));
                lastX = event.getX();
                lastY = event.getY();
                stale = true;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                lastTouchEnd = SystemClock.uptimeMillis();
                if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (model == null || getWidth() <= 0 || getHeight() <= 0) return;
        long now = SystemClock.uptimeMillis();
        boolean animating = isAnimating();
        if (stale || bitmap == null || (animating && now - lastRender >= minFrameMs)) {
            advance(now, animating);
            drawModel();
            stale = false;
        }
        if (bitmap != null) {
            source.set(0, 0, bitmap.getWidth(), bitmap.getHeight());
            target.set(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(bitmap, source, target, paint);
        }
        if (animating) postInvalidateOnAnimation();
    }

    /** Moves the animation clock on by the time since the last frame (never more than a tenth of a second). */
    private void advance(long now, boolean animating) {
        float seconds = Math.min(0.1f, Math.max(0f, (now - lastTick) / 1000f));
        lastTick = now;
        if (!animating) return;
        clock += seconds;
        if (!card && !dragging && now - lastTouchEnd > RESUME_SPIN_MS) spinYaw += SPIN_DEGREES_PER_SECOND * seconds;
    }

    private void drawModel() {
        float yaw, pitch, swing = 0f, lift = 0f;
        if (card) {
            yaw = dragYaw + (motion ? 14f * (float) Math.sin(clock * 0.9f) : 0f);
            pitch = 6f + dragPitch;
            if (motion) lift = 1.2f * (float) Math.sin(clock * 1.7f);
        } else {
            yaw = START_YAW + spinYaw + dragYaw;
            pitch = START_PITCH + dragPitch;
            if (motion) swing = 13f * (float) Math.sin(clock * 2.9f);
        }
        int renderWidth = Math.max(1, getWidth() * supersample);
        int renderHeight = Math.max(1, getHeight() * supersample);
        if (bitmap == null || bitmap.getWidth() != renderWidth || bitmap.getHeight() != renderHeight) {
            try {
                bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888);
                pixels = new int[renderWidth * renderHeight];
                depth = new float[renderWidth * renderHeight];
            } catch (OutOfMemoryError e) {
                releaseBuffers();
                model = null;
                return;
            }
        }
        long started = System.nanoTime();
        renderer.render(model, texture, textureWidth, textureHeight, yaw, pitch, swing, lift,
                pixels, depth, renderWidth, renderHeight);
        bitmap.setPixels(pixels, 0, renderWidth, 0, 0, renderWidth, renderHeight);
        lastRender = SystemClock.uptimeMillis();
        adaptQuality((System.nanoTime() - started) / 1_000_000f);
    }

    /** If drawing takes too long on this device, draw at the view's own size, and then less often. */
    private void adaptQuality(float milliseconds) {
        averageMs = rendered == 0 ? milliseconds : averageMs * 0.85f + milliseconds * 0.15f;
        rendered++;
        if (rendered < 12) return;
        if (supersample > 1 && averageMs > 9f) {
            // The next picture is drawn at the view's own size; drawModel makes the smaller buffers when it sees the mismatch.
            supersample = 1;
            rendered = 0;
            stale = true;
        } else if (supersample == 1 && averageMs > 14f && minFrameMs < 33L) {
            minFrameMs = 33L;
            rendered = 0;
        }
    }

    private void releaseBuffers() {
        if (bitmap != null) bitmap.recycle();
        bitmap = null;
        pixels = null;
        depth = null;
    }
}

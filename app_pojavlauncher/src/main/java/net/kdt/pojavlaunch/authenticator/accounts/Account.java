package net.kdt.pojavlaunch.authenticator.accounts;


import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.Log;

import net.kdt.pojavlaunch.*;
import net.kdt.pojavlaunch.authenticator.AuthType;
import net.kdt.pojavlaunch.skin.SkinTexture;
import net.kdt.pojavlaunch.utils.FileUtils;
import net.kdt.pojavlaunch.utils.JSONUtils;

import java.io.*;
import java.net.URL;

import android.graphics.Bitmap;

import androidx.annotation.Keep;

import com.google.gson.JsonParseException;

import org.apache.commons.io.IOUtils;

@Keep
public class Account {
    public transient File mSaveLocation;
    public String accessToken = "0"; // access token
    public String profileId = "00000000-0000-0000-0000-000000000000"; // profile UUID, for obtaining skin
    public String username = "Steve";
    public AuthType authType = AuthType.LOCAL;
    public boolean isMicrosoft = false;
    public String refreshToken = "0";
    public String xuid;
    public long expiresAt;
    private transient Bitmap mFaceCache;
    private static Bitmap sSteveFace;

    protected Account() {}

    public void updateSkinFace() {
        String skinFaceUrlTemplate = authType.skinUrl;
        if(skinFaceUrlTemplate == null) return;
        String skinFaceUrl = String.format(skinFaceUrlTemplate, username);
        try {
            Log.i("SkinLoader", "Updating skin face...");
            File skinFile = getSkinFaceFile();
            // Streaming it directly breaks on some devices
            byte[] skinBytes = IOUtils.toByteArray(new URL(skinFaceUrl));
            Bitmap skinBitmap = BitmapFactory.decodeByteArray(skinBytes, 0, skinBytes.length);
            if(skinBitmap == null) return;
            // The 3D viewer on the home screen needs the whole skin, not only the face.
            if(SkinTexture.isSkinSize(skinBitmap.getWidth(), skinBitmap.getHeight())) {
                saveSkinTexture(skinBytes);
            }
            Bitmap skinFace = new SkinHeadRenderer().render(100, skinBitmap);
            skinBitmap.recycle();
            if(skinFace == null) return;
            try(FileOutputStream fileOutputStream = new FileOutputStream(skinFile)) {
                skinFace.compress(Bitmap.CompressFormat.WEBP, 90, fileOutputStream);
            }
            // The next getSkinFace() reads the new file instead of the face kept from before
            mFaceCache = null;
            Log.i("SkinLoader", "Update skin face success");
        } catch (IOException e) {
            // Skin refresh limit, no internet connection, etc...
            // Simply ignore updating skin face
            Log.w("SkinLoader", "Could not update skin face", e);
        }
    }

    public boolean isLocal(){
        return accessToken.equals("0");
    }
    
    public void save() throws IOException {
        FileUtils.ensureParentDirectory(mSaveLocation);
        JSONUtils.writeToFile(mSaveLocation, this);
    }

    public Account reload() {
        try {
            Account account = JSONUtils.readFromFile(mSaveLocation, Account.class);
            if(account == null) return null;
            account.mSaveLocation = mSaveLocation;
            return account;
        }catch (IOException | JsonParseException e) {
            return null;
        }
     }

    /**
     * An account without a sign-in. It has no skin, so it shows the offline avatar. An Ely.by or Microsoft account is
     * never offline, even while its token is being renewed.
     */
    public boolean isOffline() {
        return authType == AuthType.LOCAL && isLocal();
    }

    public Bitmap getSkinFace(){
        if(isOffline()) {
            Bitmap avatar = OfflineAvatar.get();
            return avatar != null ? avatar : getSteveFace();
        }
        File skinFaceFile = getSkinFaceFile();
        if(!skinFaceFile.exists()) return null;
        if(mFaceCache == null) {
            mFaceCache = BitmapFactory.decodeFile(skinFaceFile.getAbsolutePath());
        }
        return mFaceCache;
    }

    /**
     * Face shown for offline (local) accounts: a small original 8x8 pixel-art head, scaled up with
     * hard edges so every pixel stays sharp. Premium accounts show their real skin instead.
     */
    private static final String[] LOCAL_FACE = {
            "HHHHHHHH",
            "HHHHHHHH",
            "HHSSSSHH",
            "SWGSSWGS",
            "SSSSSSSS",
            "SCSSSSCS",
            "SSMMMMSS",
            "DSSSSSSD",
    };

    private static int localFaceColor(char code) {
        switch (code) {
            case 'H': return Color.rgb(54, 44, 40);
            case 'S': return Color.rgb(224, 172, 128);
            case 'W': return Color.rgb(245, 247, 250);
            case 'G': return Color.rgb(46, 125, 90);
            case 'C': return Color.rgb(232, 148, 120);
            case 'M': return Color.rgb(150, 76, 62);
            case 'D': return Color.rgb(204, 152, 110);
            default: return Color.TRANSPARENT;
        }
    }

    private static synchronized Bitmap getSteveFace() {
        if (sSteveFace != null && !sSteveFace.isRecycled()) return sSteveFace;
        int cells = LOCAL_FACE.length;
        Bitmap small = Bitmap.createBitmap(cells, cells, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < cells; y++) {
            for (int x = 0; x < cells; x++) {
                small.setPixel(x, y, localFaceColor(LOCAL_FACE[y].charAt(x)));
            }
        }
        // filter = false keeps hard pixel edges instead of blurring them
        Bitmap face = Bitmap.createScaledBitmap(small, 96, 96, false);
        if (face != small) small.recycle();
        sSteveFace = face;
        return face;
    }
    private File getSkinFaceFile() {
        return new File(Tools.DIR_CACHE,  "skin-face-" + profileId +"-"+authType.name() + ".webp");
    }

    private File getSkinTextureFile() {
        return new File(Tools.DIR_CACHE, "skin-" + profileId + "-" + authType.name() + ".png");
    }

    /** The whole skin saved by updateSkinFace(), or null for an offline account or while none has been saved. */
    public SkinTexture getSkinTexture() {
        if(isOffline()) return null;
        File file = getSkinTextureFile();
        if(!file.exists()) return null;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
        if(bitmap == null) return null;
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        bitmap.recycle();
        return SkinTexture.of(pixels, width, height);
    }

    /** How long ago the saved skin was downloaded, or Long.MAX_VALUE when there is none. */
    public long getSkinTextureAgeMillis() {
        File file = getSkinTextureFile();
        return file.exists() ? Math.max(0, System.currentTimeMillis() - file.lastModified()) : Long.MAX_VALUE;
    }

    private void saveSkinTexture(byte[] pngBytes) {
        File target = getSkinTextureFile();
        File temp = new File(target.getParentFile(), target.getName() + ".tmp");
        try(FileOutputStream stream = new FileOutputStream(temp)) {
            stream.write(pngBytes);
        } catch (IOException e) {
            Log.w("SkinLoader", "Could not save the skin", e);
            return;
        }
        // Rename in one step so the viewer never reads a half-written file
        if(!temp.renameTo(target)) {
            Log.w("SkinLoader", "Could not replace the saved skin");
            temp.delete();
        }
    }
}

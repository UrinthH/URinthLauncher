package net.kdt.pojavlaunch.authenticator.accounts;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import git.artdeell.mojo.R;

/**
 * The picture shown for offline accounts, which have no skin of their own. Only offline accounts use it:
 * an Ely.by or Microsoft account always shows the face of its own skin (see Account.getSkinFace).
 */
public final class OfflineAvatar {
    private static Context sContext;
    private static Bitmap sBitmap;

    private OfflineAvatar() {}

    /** Remembers the application so the picture can be read the first time an offline account asks for it. */
    public static void attach(Context context) {
        sContext = context.getApplicationContext();
    }

    /** The avatar, or null when it cannot be read (the caller then uses a generated face). */
    public static synchronized Bitmap get() {
        if (sBitmap != null && !sBitmap.isRecycled()) return sBitmap;
        if (sContext == null) return null;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false; // the picture is a fixed size, not tied to the screen density
            sBitmap = BitmapFactory.decodeResource(sContext.getResources(), R.drawable.urinth_offline_avatar, options);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w("OfflineAvatar", "Could not read the offline avatar", e);
        }
        return sBitmap;
    }
}

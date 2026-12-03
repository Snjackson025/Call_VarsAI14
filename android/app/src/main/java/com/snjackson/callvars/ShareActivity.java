package com.snjackson.callvars;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/**
 * 3.9 share target: "Share > Call_Vars" for photos and videos from any app, like the AIXcore glasses app's album.
 * Invisible: it hands the share to the call screen in the app's own task (so there is never a second call screen
 * inside the other app), passing on read access to the shared items, then closes.
 */
public final class ShareActivity extends Activity {
    static final String EXTRA_REFERRER = "callvars_share_referrer";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Intent in = getIntent();
        try {
            Intent out = new Intent(this, MainActivity.class)
                    .setAction(in.getAction())
                    .setType(in.getType())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (in.getExtras() != null) out.putExtras(in.getExtras());
            ClipData clip = in.getClipData();
            if (clip == null) {
                Uri one = null;
                try { one = in.getParcelableExtra(Intent.EXTRA_STREAM); } catch (Exception ignored) { }
                if (one != null) clip = ClipData.newRawUri("shared", one);
            }
            if (clip != null) out.setClipData(clip);
            Uri ref = getReferrer();
            if (ref != null && "android-app".equals(ref.getScheme())) out.putExtra(EXTRA_REFERRER, ref.getHost());
            startActivity(out);
        } catch (Exception ignored) {
        }
        finish();
    }
}

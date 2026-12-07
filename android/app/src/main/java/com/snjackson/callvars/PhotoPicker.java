package com.snjackson.callvars;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;

import java.util.ArrayList;
import java.util.List;

/**
 * 4.4.3: the Android system Photo Picker (no photo or video permission needed). The app's activities are plain Activities,
 * so this uses the AndroidX contracts' intents with startActivityForResult; on phones without the picker the contract
 * falls back to the system document picker by itself.
 */
final class PhotoPicker {
    static final int IMAGES = 1, VIDEOS = 2, BOTH = 3;

    private PhotoPicker() {}

    private static ActivityResultContracts.PickVisualMedia.VisualMediaType type(int kind) {
        if (kind == IMAGES) return ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE;
        if (kind == VIDEOS) return ActivityResultContracts.PickVisualMedia.VideoOnly.INSTANCE;
        return ActivityResultContracts.PickVisualMedia.ImageAndVideo.INSTANCE;
    }

    /** The picker intent for one item (max 1) or several (max 2 or more). */
    static Intent intent(Context c, int kind, int max) {
        PickVisualMediaRequest req = new PickVisualMediaRequest.Builder().setMediaType(type(kind)).build();
        if (max > 1) return new ActivityResultContracts.PickMultipleVisualMedia(max).createIntent(c, req);
        return new ActivityResultContracts.PickVisualMedia().createIntent(c, req);
    }

    /** Every picked item in a picker result (single or multiple). */
    static List<Uri> uris(Intent data) {
        List<Uri> out = new ArrayList<>();
        if (data == null) return out;
        ClipData cd = data.getClipData();
        if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) {
            Uri u = cd.getItemAt(i).getUri();
            if (u != null && !out.contains(u)) out.add(u);
        }
        if (data.getData() != null && !out.contains(data.getData())) out.add(0, data.getData());
        return out;
    }
}

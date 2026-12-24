package com.everythingmoe.app;

import android.content.Context;
import android.net.Uri;

import androidx.core.content.FileProvider;

import java.io.File;

/** Shares files the toolbox saved through a content URI from the app's FileProvider. */
final class SavedFiles {

    private SavedFiles() {
    }

    static String authority(Context context) {
        return context.getPackageName() + ".files";
    }

    static Uri uriFor(Context context, File file) {
        return FileProvider.getUriForFile(context, authority(context), file);
    }
}

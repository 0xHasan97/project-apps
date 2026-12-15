package com.everythingmoe.app;

/**
 * Reports back a sound track decoded for a film the phone's own decoders refused.
 * Always called on the UI thread.
 */
interface SoundsDecoded {
    /** soundPath is the finished file, or null when nothing could be decoded. */
    void onDecoded(String soundPath, String note);
}

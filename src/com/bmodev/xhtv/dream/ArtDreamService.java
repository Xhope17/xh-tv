package com.bmodev.xhtv.dream;

import android.service.dreams.DreamService;
import android.view.KeyEvent;

public class ArtDreamService extends DreamService {

    private ArtGalleryView galleryView;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);
        setFullscreen(true);
        setScreenBright(true);
        galleryView = new ArtGalleryView(this);
        setContentView(galleryView);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (galleryView != null) galleryView.start();
    }

    @Override
    public void onDreamingStopped() {
        super.onDreamingStopped();
        if (galleryView != null) galleryView.stop();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT && galleryView != null) {
                galleryView.showNextArtwork();
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT && galleryView != null) {
                galleryView.showPreviousArtwork();
                return true;
            }
            finish();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}

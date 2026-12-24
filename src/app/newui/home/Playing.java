// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** What plays on the phone, with its controls. Android shows an app this only with access to notifications; without, or in silence, the card is gone. */
@SuppressLint("ViewConstructor")
final class Playing extends LinearLayout {
    private final Ui ui;
    private final ImageView art, play;
    private final TextView title, by;
    private final MediaSessionManager sessions;
    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaController now;

    private final MediaController.Callback changes = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { show(); }
        @Override public void onMetadataChanged(MediaMetadata m) { show(); }
        @Override public void onSessionDestroyed() { look(); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener others = list -> pick(list);

    Playing(Ui ui) {
        super(ui.a);
        this.ui = ui;
        sessions = ui.a.getSystemService(MediaSessionManager.class);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(ui.dp(12), ui.dp(12), ui.dp(8), ui.dp(12));
        ui.clear(this, 26);
        art = new ImageView(ui.a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ui.lit(art, 16);
        addView(art, Ui.at(ui.dp(56), ui.dp(56)));
        LinearLayout words = ui.column();
        title = ui.text("", 16, ui.t.ink);
        title.setTypeface(ui.bold);
        by = ui.text("", 14, ui.t.faint);
        by.setPadding(0, ui.dp(5), 0, 0);
        words.addView(title);
        words.addView(by);
        addView(words, new LayoutParams(0, Ui.WRAP, 1));
        ((LayoutParams) words.getLayoutParams()).setMargins(ui.dp(13), 0, ui.dp(6), 0);
        key(R.drawable.ic_back, R.string.previous, () -> now.getTransportControls().skipToPrevious());
        play = key(R.drawable.ic_play, R.string.play, () -> {
            PlaybackState s = now.getPlaybackState();
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING) now.getTransportControls().pause();
            else now.getTransportControls().play();
        });
        key(R.drawable.ic_next, R.string.next, () -> now.getTransportControls().skipToNext());
        setOnClickListener(v -> {
            if (now != null) {
                android.content.Intent i = ui.a.getPackageManager().getLaunchIntentForPackage(now.getPackageName());
                if (i != null) ui.go(i);
            }
        });
        setVisibility(GONE);
    }

    private ImageView key(int icon, int name, Runnable go) {
        ImageView v = ui.icon(icon, ui.t.ink, 10);
        v.setContentDescription(ui.a.getString(name));
        ui.press(v);
        v.setOnClickListener(x -> { if (now != null) go.run(); });
        addView(v, Ui.at(ui.dp(42), ui.dp(42)));
        return v;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        look();
        if (!Notes.allowed(ui.a)) return;
        try {
            sessions.addOnActiveSessionsChangedListener(others, new ComponentName(ui.a, Notes.class), main);
        } catch (SecurityException e) {
            android.util.Log.w("NewUI", "no sessions", e);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        sessions.removeOnActiveSessionsChangedListener(others);
        if (now != null) now.unregisterCallback(changes);
        now = null;
        super.onDetachedFromWindow();
    }

    private void look() {
        List<MediaController> list = null;
        try {
            if (Notes.allowed(ui.a)) list = sessions.getActiveSessions(new ComponentName(ui.a, Notes.class));
        } catch (SecurityException e) {
            // Access was taken back.
        }
        pick(list);
    }

    private void pick(List<MediaController> list) {
        if (now != null) now.unregisterCallback(changes);
        now = null;
        if (list != null) {
            for (MediaController c : list) {
                PlaybackState s = c.getPlaybackState();
                if (now == null && c.getMetadata() != null || s != null && s.getState() == PlaybackState.STATE_PLAYING) {
                    now = c;
                    if (s != null && s.getState() == PlaybackState.STATE_PLAYING) break;
                }
            }
        }
        if (now != null) now.registerCallback(changes, main);
        show();
    }

    private void show() {
        MediaMetadata m = now == null ? null : now.getMetadata();
        CharSequence name = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_TITLE);
        setVisibility(name == null ? View.GONE : View.VISIBLE);
        if (name == null) return;
        title.setText(name);
        by.setText(m.getText(MediaMetadata.METADATA_KEY_ARTIST));
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) art.setImageDrawable(null);
        else art.setImageBitmap(b);
        PlaybackState s = now.getPlaybackState();
        play.setImageResource(s != null && s.getState() == PlaybackState.STATE_PLAYING ? R.drawable.ic_pause : R.drawable.ic_play);
    }
}

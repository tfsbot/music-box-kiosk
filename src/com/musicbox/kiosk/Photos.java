package com.musicbox.kiosk;

import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shows only pictures and videos taken with this phone's camera. No sharing, no cloud. */
public class Photos extends Activity {
    private static class Item {
        final Uri uri; final boolean video;
        Item(Uri u, boolean v) { uri = u; video = v; }
    }

    private final List<Item> items = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newFixedThreadPool(2);
    private final LruCache<Uri, Bitmap> thumbs = new LruCache<Uri, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(Uri k, Bitmap b) { return b.getByteCount(); }
    };
    private FrameLayout root, viewer;
    private GridView grid;
    private TextView empty;
    private int shown;
    private Uri openFirst;  // set when the camera asks to show a picture

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setVerticalSpacing(dp(3)); grid.setHorizontalSpacing(dp(3));
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, i, id) -> show(i));
        empty = label("No pictures yet.\nTap Camera to take one!", 22);
        root.addView(grid);
        root.addView(empty);
        viewer = new FrameLayout(this);
        viewer.setBackgroundColor(Color.BLACK);
        viewer.setVisibility(View.GONE);
        root.addView(viewer);
        setContentView(root);
        openFirst = getIntent().getData();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        closeViewer();
        openFirst = i.getData();
    }
    @Override protected void onStart() { super.onStart(); load(); }
    @Override protected void onStop() { super.onStop(); stopVideo(); }
    @Override protected void onDestroy() { work.shutdownNow(); super.onDestroy(); }
    @Override public void onBackPressed() {
        if (viewer.getVisibility() == View.VISIBLE) closeViewer(); else super.onBackPressed();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView label(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(Color.WHITE); t.setGravity(Gravity.CENTER);
        return t;
    }

    private void load() {
        work.execute(() -> {
            List<Item> found = new ArrayList<>();
            try (Cursor c = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                    new String[]{"_id", "media_type"},
                    "media_type IN (1,3) AND relative_path LIKE 'DCIM/%'", null, "date_added DESC, _id DESC")) {
                while (c != null && c.moveToNext()) {
                    boolean video = c.getInt(1) == 3;
                    found.add(new Item(ContentUris.withAppendedId(video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)), video));
                }
            } catch (SecurityException ignored) { }  // lockdown not set up, so no photo permission
            ui.post(() -> {
                if (isDestroyed()) return;
                items.clear(); items.addAll(found);
                adapter.notifyDataSetChanged();
                empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                if (openFirst != null && !items.isEmpty()) show(indexOf(openFirst));
                else if (shown >= items.size()) closeViewer();
                openFirst = null;
            });
        });
    }

    /** Matches by id; anything unknown falls back to the newest picture. */
    private int indexOf(Uri u) {
        for (int i = 0; i < items.size(); i++)
            if (items.get(i).uri.getLastPathSegment().equals(u.getLastPathSegment())) return i;
        return 0;
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup parent) {
            FrameLayout cell = (FrameLayout) v;
            if (cell == null) {
                cell = new FrameLayout(Photos.this);
                ImageView img = new ImageView(Photos.this);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setBackgroundColor(0xFF222944);
                cell.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
                TextView tag = label("VIDEO", 12);
                tag.setBackgroundColor(0xAA000000);
                tag.setPadding(dp(6), dp(2), dp(6), dp(2));
                cell.addView(tag, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START));
            }
            Item it = items.get(i);
            cell.setContentDescription((it.video ? "Video " : "Picture ") + (i + 1));
            cell.getChildAt(1).setVisibility(it.video ? View.VISIBLE : View.GONE);
            ImageView img = (ImageView) cell.getChildAt(0);
            img.setTag(it.uri);
            Bitmap hit = thumbs.get(it.uri);
            img.setImageBitmap(hit);
            if (hit == null) work.execute(() -> {
                try {
                    Bitmap b = getContentResolver().loadThumbnail(it.uri, new Size(320, 320), null);
                    ui.post(() -> { thumbs.put(it.uri, b); if (it.uri.equals(img.getTag())) img.setImageBitmap(b); });
                } catch (Exception ignored) { }  // unreadable file: leave the plain tile
            });
            return cell;
        }
    };

    // ---- Full-screen viewer: swipe for next/previous, back to close ----

    private VideoView video;

    private void show(int i) {
        if (i < 0 || i >= items.size()) return;
        shown = i;
        stopVideo();
        viewer.removeAllViews();
        viewer.setVisibility(View.VISIBLE);
        Item it = items.get(i);
        FrameLayout.LayoutParams fill = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        if (it.video) {
            video = new VideoView(this);
            MediaController mc = new MediaController(this);
            video.setMediaController(mc);
            mc.setAnchorView(video);
            video.setVideoURI(it.uri);
            video.setOnErrorListener((m, a, b) -> true);
            video.start();
            viewer.addView(video, fill);
            return;
        }
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        viewer.addView(img, fill);
        work.execute(() -> {
            try {
                Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), it.uri), (d, info, s) -> {
                    int big = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    d.setTargetSampleSize(Math.max(1, big / 1600));
                });
                ui.post(() -> img.setImageBitmap(b));
            } catch (Exception ignored) { }
        });
    }

    private void stopVideo() { if (video != null) { video.stopPlayback(); video = null; } }
    private void closeViewer() {
        stopVideo();
        viewer.removeAllViews();
        viewer.setVisibility(View.GONE);
    }

    private GestureDetector swipes;
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (swipes == null) swipes = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(b.getX() - a.getX()) < dp(60) || Math.abs(vx) < Math.abs(vy)) return false;
                show(shown + (vx < 0 ? 1 : -1));
                return true;
            }
        });
        if (viewer.getVisibility() == View.VISIBLE && swipes.onTouchEvent(e)) return true;
        return super.dispatchTouchEvent(e);
    }
}

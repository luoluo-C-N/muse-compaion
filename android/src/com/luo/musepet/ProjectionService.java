package com.luo.musepet;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.DisplayMetrics;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/**
 * 录屏备用采集路线：无障碍 takeScreenshot 不可用时，用 MediaProjection 抓屏。
 *
 * <p>和主路线同一套门槛（通过 {@link PetService#projectionAllowed()} 判断）：
 * 锁屏、暂停、静音、键盘弹出、敏感页、黑名单/系统界面都不看；
 * 上传最小间隔 8 秒、最长边 960、JPEG 68，和服务端既有约定一致。
 * 需要用户授权录屏，前台服务常驻通知（Android 10+ 的硬性要求）。
 */
public class ProjectionService extends Service {
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";
    private static final String CHANNEL_ID = "muse_projection";
    private static final int NOTIF_ID = 3001;

    private static volatile boolean running = false;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader reader;
    private HandlerThread thread;
    private Handler handler;
    private long lastUploadAt = 0;
    private Prefs prefs;

    public static boolean isRunning() {
        return running;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        thread = new HandlerThread("muse-projection");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIF_ID, buildNotification());
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
        if (data == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (mpm == null) { stopSelf(); return START_NOT_STICKY; }
            projection = mpm.getMediaProjection(resultCode, data);
            if (projection == null) { stopSelf(); return START_NOT_STICKY; }
            startCapture();
            running = true;
            return START_STICKY;
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
    }

    private void startCapture() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = dm.widthPixels;
        int h = dm.heightPixels;
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(this::onImage, handler);
        virtualDisplay = projection.createVirtualDisplay("muse-projection", w, h, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, handler);
    }

    private void onImage(ImageReader r) {
        Image img = null;
        try {
            img = r.acquireLatestImage();
            if (img == null) return;
            long now = System.currentTimeMillis();
            // 一起看档 1fps（ImageReader 本来就能连续出帧，别浪费）；
            // 其他档维持原采样间隔。仅在前台服务运行时生效，电池可接受。
            long interval = "together".equals(prefs.effectiveMode())
                    ? 1_000L : Math.max(8_000L, Prefs.intervalMs(prefs.effectiveMode()));
            if (now - lastUploadAt < interval) return;
            if (!PetService.projectionAllowed()) return;      // 和主路线同一套门槛
            String token = prefs.token();
            if (token.isEmpty()) return;
            Bitmap bmp = toBitmap(img);
            if (bmp == null) return;
            Bitmap out = bmp;
            int longest = Math.max(bmp.getWidth(), bmp.getHeight());
            if (longest > 960) {
                float scale = 960f / longest;
                out = Bitmap.createScaledBitmap(bmp,
                        Math.round(bmp.getWidth() * scale), Math.round(bmp.getHeight() * scale), true);
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, 68, baos);
            if (out != bmp) out.recycle();
            bmp.recycle();
            String pkg = PetService.projectionPkg();
            String appName = pkg;
            try {
                android.content.pm.PackageManager pm = getPackageManager();
                appName = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
            } catch (Exception ignored) {}
            Api.uploadFrame(baos.toByteArray(), prefs.effectiveMode(), pkg, appName, token);
            lastUploadAt = System.currentTimeMillis();
        } catch (Exception ignored) {
        } finally {
            if (img != null) {
                try { img.close(); } catch (Exception ignored) {}
            }
        }
    }

    /** Image(ImageFormat.RGBA_8888) → Bitmap；处理 rowStride 的填充。 */
    private static Bitmap toBitmap(Image img) {
        try {
            int w = img.getWidth();
            int h = img.getHeight();
            Image.Plane plane = img.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();
            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();
            int rowPadding = rowStride - pixelStride * w;
            int bitmapW = w + rowPadding / pixelStride;
            Bitmap bmp = Bitmap.createBitmap(bitmapW, h, Bitmap.Config.ARGB_8888);
            bmp.copyPixelsFromBuffer(buffer);
            if (bitmapW != w) {
                Bitmap cropped = Bitmap.createBitmap(bmp, 0, 0, w, h);
                bmp.recycle();
                return cropped;
            }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Muse 录屏备用采集",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("无障碍截图不可用时的备用抓屏通道");
            nm.createNotificationChannel(ch);
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setContentTitle("Muse 正在用录屏备用采集")
                .setContentText("和主路线同一套门槛：锁屏/暂停/静音/敏感页不看")
                .setSmallIcon(R.drawable.pet_idle)
                .setOngoing(true);
        return b.build();
    }

    @Override
    public void onDestroy() {
        running = false;
        try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Exception ignored) {}
        try { if (reader != null) reader.close(); } catch (Exception ignored) {}
        try { if (projection != null) projection.stop(); } catch (Exception ignored) {}
        try { if (thread != null) thread.quitSafely(); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

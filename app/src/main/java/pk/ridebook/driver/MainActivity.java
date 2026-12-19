package pk.ridebook.driver;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.webkit.JavascriptInterface;
import androidx.core.app.NotificationCompat;

import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_RUNTIME_PERMS = 1001;
    private static final int REQ_WEB_GEO_PERM = 1002;
    private static final int REQ_WEB_MEDIA_PERM = 1003;
    private static final String CHANNEL_ID = "ridebook_driver_alerts";

    private static final String CALL_CHANNEL_ID = "ridebook_driver_calls";

    private WebView webView;
    private ProgressBar progressBar;
    private LinearLayout offlineView;

    private String homeUrl;
    private String homeHost;

    private ValueCallback<Uri[]> filePathCallback;
    private Uri cameraImageUri;

    private GeolocationPermissions.Callback pendingGeoCallback;
    private String pendingGeoOrigin;

    private PermissionRequest pendingWebPermissionRequest;
    private AudioManager audioManager;

    private ActivityResultLauncher<Intent> fileChooserLauncher;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        homeUrl = getString(R.string.app_url);
        Uri parsedHome = Uri.parse(homeUrl);
        homeHost = parsedHome.getHost() != null ? parsedHome.getHost().toLowerCase(Locale.ROOT) : "";

        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.progressBar);
        offlineView = findViewById(R.id.offlineView);
        Button retryBtn = findViewById(R.id.retryBtn);

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        createNotificationChannel();

        fileChooserLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (filePathCallback == null) return;
                    Uri[] results = null;
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        Intent data = result.getData();
                        if (data != null && data.getData() != null) {
                            results = new Uri[]{ data.getData() };
                        } else if (data != null && data.getClipData() != null) {
                            int count = data.getClipData().getItemCount();
                            results = new Uri[count];
                            for (int i = 0; i < count; i++) {
                                results[i] = data.getClipData().getItemAt(i).getUri();
                            }
                        } else if (cameraImageUri != null) {
                            results = new Uri[]{ cameraImageUri };
                        }
                    }
                    filePathCallback.onReceiveValue(results);
                    filePathCallback = null;
                    cameraImageUri = null;
                }
        );

        configureWebView();

        retryBtn.setOnClickListener(v -> {
            offlineView.setVisibility(View.GONE);
            webView.setVisibility(View.VISIBLE);
            webView.reload();
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        requestStartupPermissions();

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            String launchUrl = getIntent() != null ? getIntent().getStringExtra("rb_open_url") : null;
            if (launchUrl != null && !launchUrl.isEmpty() && isAllowedUrl(launchUrl)) {
                webView.loadUrl(launchUrl);
            } else {
                webView.loadUrl(homeUrl);
            }
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Ride Requests & Call Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Incoming ride requests, chat messages, and in-app call alerts.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
                NotificationChannel callChannel = new NotificationChannel(
                        CALL_CHANNEL_ID,
                        "Incoming Voice Calls",
                        NotificationManager.IMPORTANCE_HIGH
                );
                callChannel.setDescription("Full-screen and heads-up WhatsApp-style incoming call alerts.");
                callChannel.enableVibration(true);
                callChannel.setVibrationPattern(new long[]{0, 400, 200, 400, 200, 400});
                Uri ringUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
                if (ringUri != null) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
                    callChannel.setSound(ringUri, attrs);
                }
                callChannel.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
                manager.createNotificationChannel(callChannel);
            }
        }
    }

    private void requestStartupPermissions() {
        List<String> needed = new ArrayList<>();
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (!hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (!hasPermission(Manifest.permission.CAMERA)) {
            needed.add(Manifest.permission.CAMERA);
        }
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_RUNTIME_PERMS);
        }
    }

    private boolean hasPermission(String perm) {
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void configureWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setGeolocationEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(settings.getUserAgentString() + " RideBookDriverAPK/2.1.49");

        webView.addJavascriptInterface(new RideBookNativeBridge(), "RideBookNative");

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null) return false;
                String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
                String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";

                if ("tel".equals(scheme) || "mailto".equals(scheme) || "sms".equals(scheme)
                        || "geo".equals(scheme) || "whatsapp".equals(scheme)) {
                    openExternal(uri);
                    return true;
                }

                if ("https".equals(scheme) || "http".equals(scheme)) {
                    if (host.equals(homeHost) || host.endsWith("." + homeHost)) {
                        return false;
                    }
                    if (host.contains("wa.me") || host.contains("whatsapp.com")
                            || host.contains("maps.google.") || host.contains("google.com") && uri.getPath() != null && uri.getPath().startsWith("/maps")) {
                        openExternal(uri);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    offlineView.setVisibility(View.VISIBLE);
                    webView.setVisibility(View.GONE);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress < 100) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(newProgress);
                } else {
                    progressBar.setVisibility(View.GONE);
                }
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        || hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                    callback.invoke(origin, true, false);
                } else {
                    pendingGeoOrigin = origin;
                    pendingGeoCallback = callback;
                    ActivityCompat.requestPermissions(
                            MainActivity.this,
                            new String[]{ Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION },
                            REQ_WEB_GEO_PERM
                    );
                }
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> {
                    List<String> neededOs = new ArrayList<>();
                    for (String res : request.getResources()) {
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)
                                && !hasPermission(Manifest.permission.RECORD_AUDIO)) {
                            neededOs.add(Manifest.permission.RECORD_AUDIO);
                        }
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)
                                && !hasPermission(Manifest.permission.CAMERA)) {
                            neededOs.add(Manifest.permission.CAMERA);
                        }
                    }
                    if (neededOs.isEmpty()) {
                        request.grant(request.getResources());
                    } else {
                        pendingWebPermissionRequest = request;
                        ActivityCompat.requestPermissions(
                                MainActivity.this,
                                neededOs.toArray(new String[0]),
                                REQ_WEB_MEDIA_PERM
                        );
                    }
                });
            }

            @Override
            public boolean onShowFileChooser(WebView webView,
                                             ValueCallback<Uri[]> filePathCallback,
                                             FileChooserParams fileChooserParams) {
                if (MainActivity.this.filePathCallback != null) {
                    MainActivity.this.filePathCallback.onReceiveValue(null);
                }
                MainActivity.this.filePathCallback = filePathCallback;

                Intent takePictureIntent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                File photoFile = createTempImageFile();
                if (photoFile != null) {
                    cameraImageUri = FileProvider.getUriForFile(
                            MainActivity.this,
                            getPackageName() + ".fileprovider",
                            photoFile
                    );
                    takePictureIntent.putExtra(MediaStore.EXTRA_OUTPUT, cameraImageUri);
                    takePictureIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                }

                Intent contentIntent = new Intent(Intent.ACTION_GET_CONTENT);
                contentIntent.addCategory(Intent.CATEGORY_OPENABLE);
                contentIntent.setType("*/*");

                Intent chooserIntent = new Intent(Intent.ACTION_CHOOSER);
                chooserIntent.putExtra(Intent.EXTRA_INTENT, contentIntent);
                chooserIntent.putExtra(Intent.EXTRA_TITLE, "Choose or Capture Photo");
                if (photoFile != null && hasPermission(Manifest.permission.CAMERA)) {
                    chooserIntent.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{ takePictureIntent });
                }

                try {
                    fileChooserLauncher.launch(chooserIntent);
                    return true;
                } catch (Exception e) {
                    MainActivity.this.filePathCallback = null;
                    cameraImageUri = null;
                    return false;
                }
            }
        });
    }

    private File createTempImageFile() {
        try {
            String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            File cacheDir = getCacheDir();
            return File.createTempFile("RB_" + timeStamp + "_", ".jpg", cacheDir);
        } catch (IOException e) {
            return null;
        }
    }

    private void openExternal(Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == REQ_WEB_GEO_PERM && pendingGeoCallback != null) {
            boolean granted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    || hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION);
            pendingGeoCallback.invoke(pendingGeoOrigin, granted, false);
            pendingGeoCallback = null;
            pendingGeoOrigin = null;
        }

        if (requestCode == REQ_WEB_MEDIA_PERM && pendingWebPermissionRequest != null) {
            List<String> grantList = new ArrayList<>();
            for (String res : pendingWebPermissionRequest.getResources()) {
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)
                        && hasPermission(Manifest.permission.RECORD_AUDIO)) {
                    grantList.add(res);
                }
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)
                        && hasPermission(Manifest.permission.CAMERA)) {
                    grantList.add(res);
                }
            }
            if (!grantList.isEmpty()) {
                pendingWebPermissionRequest.grant(grantList.toArray(new String[0]));
            } else {
                pendingWebPermissionRequest.deny();
            }
            pendingWebPermissionRequest = null;
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    private boolean isAllowedUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost() != null ? u.getHost().toLowerCase(Locale.ROOT) : "";
            return ("https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()))
                    && (host.equals(homeHost) || host.endsWith("." + homeHost));
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null || webView == null) return;
        String declineCode = intent.getStringExtra("rb_decline_call_code");
        if (declineCode != null && !declineCode.isEmpty()) {
            String safe = declineCode.replaceAll("[^A-Za-z0-9_-]", "");
            webView.post(() -> webView.evaluateJavascript(
                    "if(window.rbDeclineIncomingCall) window.rbDeclineIncomingCall('" + safe + "');",
                    null
            ));
            return;
        }
        String openUrl = intent.getStringExtra("rb_open_url");
        if (openUrl != null && isAllowedUrl(openUrl)) {
            clearIncomingCallNotification();
            webView.post(() -> webView.loadUrl(openUrl));
        }
    }

    private void showIncomingCallNotification(String code, String peerName, String route, String answerUrl) {
        try {
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            String safeUrl = isAllowedUrl(answerUrl) ? answerUrl : homeUrl;
            String title = (peerName == null || peerName.trim().isEmpty()) ? "Incoming Call" : peerName.trim();
            String body = (route == null || route.trim().isEmpty()) ? "RideBook Driver Voice Call" : route.trim();

            Intent openIntent = new Intent(this, MainActivity.class);
            openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            openIntent.putExtra("rb_open_url", safeUrl);
            PendingIntent answerPi = PendingIntent.getActivity(
                    this,
                    7711,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );

            Intent declineIntent = new Intent(this, CallActionReceiver.class);
            declineIntent.setAction(CallActionReceiver.ACTION_DECLINE_CALL);
            declineIntent.putExtra("booking_code", code == null ? "" : code);
            PendingIntent declinePi = PendingIntent.getBroadcast(
                    this,
                    7712,
                    declineIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );

            NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CALL_CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.sym_call_incoming)
                    .setContentTitle(title + " · Incoming Call")
                    .setContentText(body)
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setOngoing(true)
                    .setAutoCancel(true)
                    .setContentIntent(answerPi)
                    .setFullScreenIntent(answerPi, true)
                    .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declinePi)
                    .addAction(android.R.drawable.sym_action_call, "Answer", answerPi);

            manager.notify(CallActionReceiver.CALL_NOTIF_ID, builder.build());
        } catch (Exception ignored) {
        }
    }

    private void clearIncomingCallNotification() {
        try {
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.cancel(CallActionReceiver.CALL_NOTIF_ID);
            }
        } catch (Exception ignored) {
        }
    }

    private class RideBookNativeBridge {
        @JavascriptInterface
        public void onIncomingCall(String code, String peerName, String route, String answerUrl) {
            runOnUiThread(() -> showIncomingCallNotification(code, peerName, route, answerUrl));
        }

        @JavascriptInterface
        public void clearIncomingCall() {
            runOnUiThread(() -> clearIncomingCallNotification());
        }

        @JavascriptInterface
        public void setSpeakerphone(boolean on) {
            runOnUiThread(() -> {
                try {
                    if (audioManager != null) {
                        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                        audioManager.setSpeakerphoneOn(on);
                    }
                } catch (Exception ignored) {
                }
            });
        }
    }
}

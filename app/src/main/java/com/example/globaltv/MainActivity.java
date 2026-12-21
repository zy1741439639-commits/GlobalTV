package com.example.globaltv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory;
import com.google.android.exoplayer2.ui.PlayerView;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;
import com.google.android.exoplayer2.util.MimeTypes;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.net.HttpURLConnection;
import java.net.URL;

/** GlobalTV: built-in public live channel catalogue and M3U player. */
public class MainActivity extends Activity {
    private static final int REQUEST_PLAYLIST = 4101;
    private final ArrayList<Channel> all = new ArrayList<>();
    private final ArrayList<Channel> visible = new ArrayList<>();
    private final ArrayList<String> groups = new ArrayList<>();
    private Spinner countrySpinner;
    private ListView channelList;
    private TextView status;
    private TextView welcome;
    private ProgressBar loading;
    private ChannelAdapter adapter;
    private PlayerView playerView;
    private FrameLayout screen;
    private WebView webView;
    private TextView playbackOverlay;
    private ExoPlayer player;
    private Channel lastChannel;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private Runnable bufferingTimeout;
    private String selectedGroup = "全部国家 / 地区";
    private String currentChannel = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.rgb(8, 13, 22));
        getWindow().setNavigationBarColor(Color.rgb(8, 13, 22));
        buildUi();
        loadBuiltIn();
        String testUrl = getIntent().getStringExtra("test_url");
        if (testUrl != null && !testUrl.trim().isEmpty()) {
            screen.postDelayed(() -> play(new Channel("模拟器测试", "测试", testUrl)), 1200);
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(Color.rgb(8, 13, 22));

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(dp(16), dp(13), dp(12), dp(10));
        side.setBackgroundColor(Color.rgb(15, 24, 38));
        root.addView(side, new LinearLayout.LayoutParams(dp(310), ViewGroup.LayoutParams.MATCH_PARENT));

        TextView title = new TextView(this);
        title.setText("全球电视");
        title.setTextColor(Color.WHITE);
        title.setTextSize(25);
        title.setTypeface(null, 1);
        side.addView(title, new LinearLayout.LayoutParams(-1, dp(36)));

        TextView sub = new TextView(this);
        sub.setText("GLOBAL TV  ·  Android 9 播放诊断版");
        sub.setTextSize(11);
        sub.setTextColor(Color.rgb(130, 157, 183));
        side.addView(sub, new LinearLayout.LayoutParams(-1, dp(24)));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button usb = makeButton("U盘导入");
        Button builtin = makeButton("内置频道");
        Button netTest = makeButton("网络检测");
        buttons.addView(usb, new LinearLayout.LayoutParams(0, dp(43), 1));
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, dp(43), 1);
        b2.leftMargin = dp(4);
        buttons.addView(builtin, b2);
        LinearLayout.LayoutParams b3 = new LinearLayout.LayoutParams(0, dp(43), 1);
        b3.leftMargin = dp(4);
        buttons.addView(netTest, b3);
        side.addView(buttons, new LinearLayout.LayoutParams(-1, dp(48)));
        usb.setOnClickListener(v -> chooseFile());
        builtin.setOnClickListener(v -> loadBuiltIn());
        netTest.setOnClickListener(v -> runNetworkTest());

        TextView groupLabel = new TextView(this);
        groupLabel.setText("国家 / 地区");
        groupLabel.setTextColor(Color.rgb(170, 190, 210));
        groupLabel.setTextSize(12);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, dp(25));
        gl.topMargin = dp(5);
        side.addView(groupLabel, gl);

        countrySpinner = new Spinner(this);
        side.addView(countrySpinner, new LinearLayout.LayoutParams(-1, dp(42)));
        countrySpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < groups.size()) {
                    selectedGroup = groups.get(position);
                    filterChannels();
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });

        TextView count = new TextView(this);
        count.setText("频道列表");
        count.setTextColor(Color.rgb(170, 190, 210));
        count.setTextSize(12);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(-1, dp(26));
        countLp.topMargin = dp(3);
        side.addView(count, countLp);

        channelList = new ListView(this);
        channelList.setDividerHeight(dp(1));
        channelList.setDivider(new android.graphics.drawable.ColorDrawable(Color.rgb(29, 43, 60)));
        channelList.setSelector(android.R.drawable.list_selector_background);
        adapter = new ChannelAdapter();
        channelList.setAdapter(adapter);
        side.addView(channelList, new LinearLayout.LayoutParams(-1, 0, 1));
        channelList.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < visible.size()) play(visible.get(position));
        });

        status = new TextView(this);
        status.setText("正在载入内置频道…");
        status.setTextSize(10);
        status.setTextColor(Color.rgb(135, 166, 190));
        status.setMaxLines(2);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, dp(34));
        sl.topMargin = dp(5);
        side.addView(status, sl);

        screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.BLACK);
        root.addView(screen, new LinearLayout.LayoutParams(0, -1, 1));
        playerView = new PlayerView(this);
        playerView.setUseController(true);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        screen.addView(playerView, new FrameLayout.LayoutParams(-1, -1));

        playbackOverlay = new TextView(this);
        playbackOverlay.setTextColor(Color.WHITE);
        playbackOverlay.setTextSize(19);
        playbackOverlay.setGravity(Gravity.CENTER);
        playbackOverlay.setPadding(dp(28), dp(20), dp(28), dp(20));
        playbackOverlay.setBackgroundColor(Color.rgb(8, 17, 29));
        playbackOverlay.setVisibility(View.GONE);
        playbackOverlay.setOnClickListener(v -> {
            if (lastChannel != null) play(lastChannel);
        });
        screen.addView(playbackOverlay, new FrameLayout.LayoutParams(-1, -1));

        welcome = new TextView(this);
        welcome.setText("全球电视  1.3.0\n\n内置124个频道/官方入口\n\n中国大陆IP专区：央视与部分地方广电官方页面\n\n普通Wi-Fi直连专区：国际公开直播流；在不同网络和地区的可用性可能不同\n\n若播放一直转圈，请先点击左上角“网络检测”，查看基础网络和直播服务器是否可达\n\n遥控器：方向键选择，确认键播放；失败后可点击播放区重试");
        welcome.setTextColor(Color.rgb(190, 205, 220));
        welcome.setTextSize(18);
        welcome.setGravity(Gravity.CENTER);
        welcome.setLineSpacing(dp(6), 1.0f);
        welcome.setBackgroundColor(Color.BLACK);
        screen.addView(welcome, new FrameLayout.LayoutParams(-1, -1));
        loading = new ProgressBar(this);
        loading.setVisibility(View.GONE);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER);
        screen.addView(loading, pp);

        setContentView(root);
        channelList.requestFocus();
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(34, 113, 112)));
        b.setPadding(dp(4), 0, dp(4), 0);
        return b;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void loadBuiltIn() {
        setLoading(true);
        try (InputStream in = getAssets().open("channels.m3u")) {
            loadPlaylist(readAll(in), true);
            status.setText("内置频道已就绪 · " + all.size() + " 个 · 部分频道可能受地区限制");
        } catch (Exception e) {
            showMessage("内置频道目录读取失败：" + safe(e));
        } finally {
            setLoading(false);
        }
    }

    private void chooseFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(i, REQUEST_PLAYLIST);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.setType("*/*");
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(fallback, "选择 M3U 频道列表"), REQUEST_PLAYLIST);
            } catch (Exception ignored) {
                showMessage("设备没有可用文件选择器，请使用投影仪自带文件管理器。");
            }
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PLAYLIST || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (data.getFlags() != 0) getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
        setLoading(true);
        new Thread(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                String text = readAll(in);
                runOnUiThread(() -> {
                    setLoading(false);
                    loadPlaylist(text, false);
                    saveImported(text);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    setLoading(false);
                    showMessage("读取失败：" + safe(e));
                });
            }
        }).start();
    }

    private void saveImported(String text) {
        try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "playlist.m3u"))) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private void loadPlaylist(String text, boolean bundled) {
        ArrayList<Channel> parsed = parseM3u(text);
        if (parsed.isEmpty()) {
            showMessage("没有识别到有效频道地址。");
            return;
        }
        all.clear();
        all.addAll(parsed);
        rebuildGroups();
        filterChannels();
        welcome.setVisibility(View.VISIBLE);
        status.setText((bundled ? "内置频道" : "U盘频道") + " · " + parsed.size() + " 个");
        channelList.requestFocus();
    }

    private ArrayList<Channel> parseM3u(String text) {
        ArrayList<Channel> result = new ArrayList<>();
        String name = null;
        String group = "其他";
        String[] lines = text.replace("\r", "").split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTINF")) {
                int comma = line.indexOf(',');
                name = comma >= 0 ? line.substring(comma + 1).trim() : "未命名频道";
                String g = attr(line, "group-title");
                group = (g == null || g.trim().isEmpty()) ? "其他" : g;
            } else if (!line.startsWith("#") && (line.startsWith("http://") || line.startsWith("https://") || line.startsWith("web:"))) {
                result.add(new Channel(name == null || name.isEmpty() ? line : name, group, line));
                name = null;
                group = "其他";
            }
        }
        return result;
    }

    private String attr(String line, String key) {
        Matcher m = Pattern.compile("(?i)\\b" + Pattern.quote(key) + "\\s*=\\s*[\\\"']([^\\\"']*)[\\\"']").matcher(line);
        return m.find() ? m.group(1) : null;
    }

    private void rebuildGroups() {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        unique.add("全部国家 / 地区");
        for (Channel c : all) unique.add(c.group);
        groups.clear();
        groups.addAll(unique);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, groups);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        countrySpinner.setAdapter(a);
        countrySpinner.setSelection(0);
        selectedGroup = groups.get(0);
    }

    private void filterChannels() {
        visible.clear();
        for (Channel c : all) if ("全部国家 / 地区".equals(selectedGroup) || selectedGroup.equals(c.group)) visible.add(c);
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void play(Channel channel) {
        try {
            lastChannel = channel;
            currentChannel = channel.name;
            uiHandler.removeCallbacks(bufferingTimeout);
            welcome.setVisibility(View.GONE);
            playbackOverlay.setText("正在连接：" + channel.name + "\n\n正在请求直播数据，请稍候…");
            playbackOverlay.setVisibility(View.VISIBLE);

            if (channel.url.startsWith("web:")) {
                if (player != null) player.pause();
                playerView.setVisibility(View.GONE);
                ensureWebView();
                webView.setVisibility(View.VISIBLE);
                status.setText("正在打开官方页面：" + channel.name);
                webView.loadUrl(channel.url.substring(4));
                bufferingTimeout = () -> {
                    if (webView != null && webView.getProgress() < 100) {
                        showOverlayError("网页打开超时：" + channel.name,
                                "官方网页未能在规定时间内加载。请检查网络、系统 WebView 或该台网页服务。");
                    }
                };
                uiHandler.postDelayed(bufferingTimeout, 20000);
                return;
            }

            if (webView != null) webView.setVisibility(View.GONE);
            playerView.setVisibility(View.VISIBLE);
            if (player == null) {
                DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                        .setUserAgent("Mozilla/5.0 (Linux; Android 9; TV) AppleWebKit/537.36 Chrome/120.0 Safari/537.36")
                        .setAllowCrossProtocolRedirects(true)
                        .setConnectTimeoutMs(10000)
                        .setReadTimeoutMs(12000);
                player = new ExoPlayer.Builder(this)
                        .setLoadControl(new com.google.android.exoplayer2.DefaultLoadControl.Builder()
                                .setBufferDurationsMs(1500, 12000, 1000, 1500)
                                .build())
                        .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(http))
                        .build();
                playerView.setPlayer(player);
                player.addListener(new Player.Listener() {
                    @Override public void onPlayerError(PlaybackException error) {
                        uiHandler.removeCallbacks(bufferingTimeout);
                        android.util.Log.e("GlobalTVPlayback", "PLAYBACK_ERROR:" + currentChannel
                                + ":" + error.errorCodeName, error);
                        String cause = rootCause(error);
                        showOverlayError("无法播放：" + currentChannel,
                                "错误类型：" + error.errorCodeName + "\n原因：" + cause
                                + "\n\n可能原因：直播源拒绝访问、当前网络无法连接该服务器、证书/时间错误，或设备不支持该视频编码。"
                                + "\n\n点击画面可重试；也可先点左上角“网络检测”。");
                    }
                    @Override public void onPlaybackStateChanged(int state) {
                        if (state == Player.STATE_BUFFERING) {
                            status.setText("正在缓冲：" + currentChannel);
                        } else if (state == Player.STATE_READY) {
                            uiHandler.removeCallbacks(bufferingTimeout);
                            android.util.Log.i("GlobalTVPlayback", "PLAYBACK_READY:" + currentChannel);
                            status.setText("正在播放：" + currentChannel);
                            playbackOverlay.setVisibility(View.GONE);
                        } else if (state == Player.STATE_IDLE) {
                            status.setText("播放器空闲：" + currentChannel);
                        } else if (state == Player.STATE_ENDED) {
                            status.setText("频道播放结束：" + currentChannel);
                        }
                    }
                });
            }

            MediaItem.Builder item = new MediaItem.Builder().setUri(channel.url);
            String url = channel.url.toLowerCase(Locale.US);
            if (url.contains(".m3u8") || url.contains("m3u8?")) item.setMimeType(MimeTypes.APPLICATION_M3U8);
            player.setMediaItem(item.build());
            player.prepare();
            player.setPlayWhenReady(true);
            status.setText("正在连接：" + channel.name);

            bufferingTimeout = () -> {
                if (player != null && player.getPlayWhenReady()
                        && player.getPlaybackState() == Player.STATE_BUFFERING) {
                    showOverlayError("连接超时：" + channel.name,
                            "20秒内没有收到可播放的视频数据。\n\n请点左上角“网络检测”。\n若基础网络正常而直播源检测失败，通常是当前网络无法访问该直播服务器或直播源限制地区。"
                            + "\n\n点击本区域可重试。");
                    android.util.Log.w("GlobalTVPlayback", "PLAYBACK_TIMEOUT:" + channel.name);
                }
            };
            uiHandler.postDelayed(bufferingTimeout, 20000);
        } catch (Exception e) {
            showMessage("无法播放：" + safe(e));
            showOverlayError("播放器启动失败", safe(e));
        }
    }

    private void showOverlayError(String title, String detail) {
        playbackOverlay.setText(title + "\n\n" + detail);
        playbackOverlay.setVisibility(View.VISIBLE);
        status.setText(title);
    }

    private String rootCause(Throwable error) {
        Throwable t = error;
        for (int i = 0; i < 8 && t.getCause() != null && t.getCause() != t; i++) t = t.getCause();
        String msg = t.getMessage();
        return t.getClass().getSimpleName() + (msg == null ? "" : ": " + msg);
    }

    private void runNetworkTest() {
        status.setText("正在检测网络与直播服务器…");
        playbackOverlay.setText("网络检测中…\n\n正在检查基础网络和 NHK 直播服务器。");
        playbackOverlay.setVisibility(View.VISIBLE);
        new Thread(() -> {
            String base = probeEndpoint("https://www.baidu.com/");
            String stream = probeEndpoint("https://masterpl.hls.nhkworld.jp/hls/w/live/smarttv.m3u8");
            String report = "网络检测结果（GlobalTV 1.3.0）\\n"
                    + "设备：" + Build.MANUFACTURER + " " + Build.MODEL
                    + " / Android " + Build.VERSION.RELEASE + "\\n\\n"
                    + "基础网络（百度）： " + base
                    + "\\n\\n国际直播源（NHK）： " + stream
                    + "\\n\\n若基础网络成功但直播源失败，通常是 DNS、地区访问、TLS 证书或直播服务器限制。"
                    + "\\n\\n请拍下此检测结果发给技术支持。";
            runOnUiThread(() -> {
                playbackOverlay.setText(report);
                playbackOverlay.setVisibility(View.VISIBLE);
                status.setText("网络检测完成");
            });
        }, "GlobalTV-Network-Test").start();
    }

    private String probeEndpoint(String endpoint) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(endpoint).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(7000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 9; TV) AppleWebKit/537.36 Chrome/120.0 Safari/537.36");
            connection.setRequestProperty("Range", "bytes=0-511");
            int code = connection.getResponseCode();
            InputStream in = (code >= 200 && code < 400) ? connection.getInputStream() : connection.getErrorStream();
            byte[] b = new byte[512];
            int n = in == null ? -1 : in.read(b);
            if (in != null) in.close();
            String first = n > 0 ? new String(b, 0, n, StandardCharsets.UTF_8).trim() : "";
            if (endpoint.contains(".m3u8") && !first.startsWith("#EXTM3U") && code < 400)
                return "HTTP " + code + "，但返回内容不是 HLS 清单";
            return "HTTP " + code + (n > 0 ? "，已收到数据" : "，无数据");
        } catch (Exception e) {
            return e.getClass().getSimpleName() + "：" + (e.getMessage() == null ? "无详细信息" : e.getMessage());
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void ensureWebView() {
        if (webView != null) return;
        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setUserAgentString("Mozilla/5.0 (Linux; Android 9; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                uiHandler.removeCallbacks(bufferingTimeout);
                android.util.Log.i("GlobalTVPlayback", "WEB_PAGE_LOADED:" + currentChannel + ":" + url);
                status.setText("官方页面已加载：" + currentChannel + "；若视频区空白，请更新系统 WebView 或使用官方客户端");
                playbackOverlay.setVisibility(View.GONE);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    uiHandler.removeCallbacks(bufferingTimeout);
                    showOverlayError("官方页面加载失败：" + currentChannel,
                            "WebView 错误代码：" + error.getErrorCode() + "\n原因：" + error.getDescription());
                }
            }
        });
        screen.addView(webView, new FrameLayout.LayoutParams(-1, -1));
    }

    private String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) {
            out.write(buffer, 0, n);
            if (out.size() > 4 * 1024 * 1024) throw new Exception("频道列表过大");
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8).replace("\uFEFF", "");
    }

    private void setLoading(boolean value) { if (loading != null) loading.setVisibility(value ? View.VISIBLE : View.GONE); }
    private void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        if (status != null) status.setText(message);
    }
    private String safe(Exception e) { return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && player != null && player.isPlaying()) {
            player.pause();
            status.setText("已暂停");
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override protected void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        if (playerView != null) playerView.setPlayer(null);
        if (webView != null) { webView.stopLoading(); webView.destroy(); webView = null; }
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }

    private final class ChannelAdapter extends BaseAdapter {
        @Override public int getCount() { return visible.size(); }
        @Override public Object getItem(int position) { return visible.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView title, subtitle;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                title = (TextView) row.getChildAt(0);
                subtitle = (TextView) row.getChildAt(1);
            } else {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(9), dp(8), dp(7), dp(7));
                title = new TextView(MainActivity.this);
                title.setTextColor(Color.WHITE);
                title.setTextSize(14);
                title.setSingleLine(true);
                subtitle = new TextView(MainActivity.this);
                subtitle.setTextColor(Color.rgb(127, 159, 185));
                subtitle.setTextSize(10);
                row.addView(title, new LinearLayout.LayoutParams(-1, dp(22)));
                row.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(16)));
                row.setBackgroundResource(android.R.drawable.list_selector_background);
            }
            Channel c = visible.get(position);
            title.setText(c.name);
            subtitle.setText(c.group);
            return row;
        }
    }

    private static final class Channel {
        final String name, group, url;
        Channel(String name, String group, String url) { this.name = name; this.group = group; this.url = url; }
    }
}

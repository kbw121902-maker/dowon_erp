package com.dowonsd.erp;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import java.io.OutputStream;

/**
 * 도원에스디 ERP 웹 시스템을 앱 화면으로 보여주는 액티비티.
 * - 로그인 상태(쿠키) 유지
 * - ERP 주소 밖의 링크는 외부 브라우저로 열기
 * - 파일 업로드 / 다운로드(엑셀 등) 지원
 * - 뒤로가기 = 이전 페이지
 */
public class MainActivity extends Activity {

    private static final int REQ_FILE_CHOOSER = 1001;

    private WebView webView;
    private ProgressBar progressBar;
    private ValueCallback<Uri[]> filePathCallback;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);

        webView = new WebView(this);
        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        FrameLayout.LayoutParams pbParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP);
        root.addView(progressBar, pbParams);

        setContentView(root);
        applySystemBarInsets(root);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        // 웹 쪽에서 "앱으로 접속했는지" 구분할 수 있도록 표시를 붙여 둡니다.
        s.setUserAgentString(s.getUserAgentString() + " DowonERPApp/" + BuildConfig.VERSION_NAME);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

        webView.addJavascriptInterface(new DownloadBridge(), "DowonApp");
        webView.setWebViewClient(new ErpWebViewClient());
        webView.setWebChromeClient(new ErpChromeClient());
        webView.setDownloadListener(this::handleDownload);

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(BuildConfig.START_URL);
        }
    }

    /** 안드로이드 15 이상에서 화면이 상태바/키보드 밑으로 들어가지 않게 여백을 줍니다. */
    private void applySystemBarInsets(View root) {
        // 안드로이드 15(API 35)부터는 화면이 시스템 바 밑까지 확장되므로 직접 여백 처리
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.ime()
                                | WindowInsets.Type.displayCutout());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return WindowInsets.CONSUMED;
            });
        }
    }

    // ---------------------------------------------------------------- 페이지 이동

    private boolean isErpUrl(Uri uri) {
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null) return false;
        if (!scheme.equals("https") && !scheme.equals("http")) return false;
        String appHost = BuildConfig.APP_HOST;
        return host.equalsIgnoreCase(appHost) || host.toLowerCase().endsWith("." + appHost);
    }

    private class ErpWebViewClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (isErpUrl(uri)) return false; // ERP 안의 페이지는 앱 안에서 열기
            // 그 밖의 링크(외부 사이트, 전화, 메일 등)는 휴대폰의 다른 앱으로 넘기기
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (ActivityNotFoundException e) {
                toast("이 링크를 열 수 있는 앱이 없어요.");
            }
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            progressBar.setVisibility(View.VISIBLE);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            progressBar.setVisibility(View.GONE);
            CookieManager.getInstance().flush();
            injectDownloadHelpers(view);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                showOfflinePage(view, request.getUrl().toString());
            }
        }
    }

    private void showOfflinePage(WebView view, String failedUrl) {
        String retryUrl = failedUrl.replace("'", "%27").replace("\"", "%22");
        String html = "<!DOCTYPE html><html><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>body{font-family:sans-serif;display:flex;flex-direction:column;align-items:center;"
                + "justify-content:center;height:90vh;margin:0;color:#333;text-align:center;padding:0 24px}"
                + "h2{margin:0 0 8px}p{color:#666;margin:0 0 24px}"
                + "button{background:#1F3A5F;color:#fff;border:0;border-radius:8px;padding:14px 28px;font-size:16px}"
                + "</style></head><body><h2>연결할 수 없어요</h2>"
                + "<p>인터넷 연결을 확인한 뒤 다시 시도해 주세요.</p>"
                + "<button onclick=\"location.href='" + retryUrl + "'\">다시 시도</button>"
                + "</body></html>";
        view.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
    }

    // ---------------------------------------------------------------- 진행 표시 / 파일 업로드

    private class ErpChromeClient extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            progressBar.setProgress(newProgress);
            progressBar.setVisibility(newProgress < 100 ? View.VISIBLE : View.GONE);
        }

        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                         FileChooserParams params) {
            if (filePathCallback != null) {
                filePathCallback.onReceiveValue(null);
            }
            filePathCallback = callback;
            Intent intent = params.createIntent();
            if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            }
            try {
                startActivityForResult(intent, REQ_FILE_CHOOSER);
            } catch (ActivityNotFoundException e) {
                filePathCallback = null;
                toast("파일을 선택할 수 있는 앱이 없어요.");
                return false;
            }
            return true;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE_CHOOSER) {
            if (filePathCallback == null) return;
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) {
                        result[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            filePathCallback.onReceiveValue(result);
            filePathCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    // ---------------------------------------------------------------- 다운로드

    private void handleDownload(String url, String userAgent, String contentDisposition,
                                String mimeType, long contentLength) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            // 웹페이지 안에서 만들어진 파일(엑셀 내보내기 등)은 페이지에서 직접 읽어 와 저장
            String fallback = URLUtil.guessFileName(url, contentDisposition, mimeType);
            String js = "(function(){"
                    + "var name=window.__dowonDlName||" + jsString(fallback) + ";"
                    + "window.__dowonDlName=null;"
                    + "fetch(" + jsString(url) + ").then(function(r){return r.blob();})"
                    + ".then(function(b){var fr=new FileReader();"
                    + "fr.onloadend=function(){DowonApp.saveBase64(fr.result,name,b.type||" + jsString(mimeType) + ");};"
                    + "fr.readAsDataURL(b);})"
                    + ".catch(function(e){DowonApp.failed(String(e));});"
                    + "})();";
            webView.evaluateJavascript(js, null);
            return;
        }

        try {
            String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.setMimeType(mimeType);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null) req.addRequestHeader("Cookie", cookie);
            req.addRequestHeader("User-Agent", userAgent);
            req.setTitle(fileName);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            dm.enqueue(req);
            toast("다운로드를 시작했어요: " + fileName);
        } catch (Exception e) {
            toast("다운로드에 실패했어요.");
        }
    }

    /**
     * 웹페이지가 파일을 내려받게 할 때 쓰는 파일 이름을 기억하고,
     * 파일 주소가 너무 빨리 지워지지 않도록 잠시 늦춥니다.
     */
    private void injectDownloadHelpers(WebView view) {
        String js = "(function(){if(window.__dowonHooked)return;window.__dowonHooked=true;"
                + "var oc=HTMLAnchorElement.prototype.click;"
                + "HTMLAnchorElement.prototype.click=function(){"
                + "if(this.download)window.__dowonDlName=this.download;return oc.apply(this,arguments);};"
                + "document.addEventListener('click',function(e){"
                + "var a=e.target&&e.target.closest?e.target.closest('a[download]'):null;"
                + "if(a)window.__dowonDlName=a.getAttribute('download')||null;},true);"
                + "var orv=URL.revokeObjectURL.bind(URL);"
                + "URL.revokeObjectURL=function(u){setTimeout(function(){orv(u);},60000);};"
                + "})();";
        view.evaluateJavascript(js, null);
    }

    private class DownloadBridge {
        @JavascriptInterface
        public void saveBase64(String dataUrl, String fileName, String mimeType) {
            try {
                int comma = dataUrl.indexOf(',');
                byte[] bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT);
                String name = (fileName == null || fileName.isEmpty()) ? "download" : fileName;
                String mime = (mimeType == null || mimeType.isEmpty())
                        ? "application/octet-stream" : mimeType;

                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, name);
                values.put(MediaStore.Downloads.MIME_TYPE, mime);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);

                ContentResolver resolver = getContentResolver();
                Uri item = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (item == null) throw new IllegalStateException("insert failed");
                try (OutputStream out = resolver.openOutputStream(item)) {
                    if (out == null) throw new IllegalStateException("no stream");
                    out.write(bytes);
                }
                runOnUiThread(() -> toast("다운로드 폴더에 저장했어요: " + name));
            } catch (Exception e) {
                runOnUiThread(() -> toast("파일 저장에 실패했어요."));
            }
        }

        @JavascriptInterface
        public void failed(String message) {
            runOnUiThread(() -> toast("다운로드에 실패했어요."));
        }
    }

    // ---------------------------------------------------------------- 생명주기 / 뒤로가기

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush(); // 로그인 상태 저장
        webView.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        webView.onResume();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    // ---------------------------------------------------------------- 도우미

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private static String jsString(String s) {
        if (s == null) return "''";
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "") + "'";
    }
}

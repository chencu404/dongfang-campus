package io.github.chencu404.dongfang;

import android.app.Activity;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import org.json.JSONObject;
import org.json.JSONTokener;

public final class MainActivity extends Activity {
    private static final String APP = "https://appassets.androidplatform.net/";
    private static final String HOST = "jw.hljeu.edu.cn";
    private static final String SITE = "https://" + HOST + "/jwglxt/";
    private static final String TABLE = SITE + "kbcx/xskbcx_cxXskbcxIndex.html";
    private LinearLayout root, portal;
    private WebView local, school;

    private void message(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        window.setStatusBarColor(Color.WHITE);
        window.setNavigationBarColor(Color.WHITE);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR |
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v,i) -> {
                v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                        i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
                return i;
            });
        }
        setContentView(root);
        local = browser();
        local.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                Uri u = request.getUrl();
                String file = u.getLastPathSegment();
                if (u.toString().equals(APP+file) && Arrays.asList("index.html","mark.svg","campus.svg",
                        "app.js","core.js","forms.js","style.css").contains(file)) {
                    String mime = file.endsWith(".js") ? "application/javascript" : file.endsWith(".css") ?
                            "text/css" : file.endsWith(".svg") ? "image/svg+xml" : "text/html";
                    try {
                        return new WebResourceResponse(mime,"UTF-8",getAssets().open(file));
                    } catch(IOException ignored) {}
                }
                return denied();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri uri = req.getUrl();
                if (uri.toString().equals(APP+"portal")) openPortal();
                else if (trusted(uri) && Arrays.asList(HOST,"www.hljeu.edu.cn","jy.hljeu.edu.cn").contains(uri.getHost())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW,uri)); }
                    catch (ActivityNotFoundException e) { message("未找到浏览器"); }
                }
                return true;
            }
        });
        root.addView(local,-1,-1);
        local.loadUrl(APP+"index.html");
    }

    private WebView browser() {
        WebView w = new WebView(this);
        WebSettings p = w.getSettings();
        p.setJavaScriptEnabled(true);
        p.setDomStorageEnabled(true);
        p.setAllowFileAccess(false);
        p.setAllowContentAccess(false);
        p.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w,false);
        return w;
    }
    private static boolean trusted(Uri uri) {
        return "https".equals(uri.getScheme()) && uri.getUserInfo()==null &&
                (uri.getPort()==-1 || uri.getPort()==443);
    }
    private static WebResourceResponse denied() {
        return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
    }
    private void placeButton(LinearLayout bar, String name, Runnable run) {
        Button button = new Button(this);
        button.setText(name);
        button.setTextSize(14);
        button.setOnClickListener(v -> run.run());
        bar.addView(button,new LinearLayout.LayoutParams(0,-2,1));
    }

    // Separate viewer for the official site. No JS bridge or login form hooks.
    private void openPortal() {
        if (school!=null) return;
        portal = new LinearLayout(this);
        portal.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        placeButton(bar,"关闭",this::closePortal);
        placeButton(bar,"个人课表",() -> school.loadUrl(TABLE+"?gnmkdm=N2151&layout=default"));
        placeButton(bar,"读取列表",this::readList);
        portal.addView(bar,-1,-2);
        TextView help = new TextView(this);
        help.setText(R.string.portal_tip);
        help.setPadding(8,8,8,18);
        portal.addView(help,-1,-2);
        school = browser();
        school.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
        school.getSettings().setUseWideViewPort(true);
        school.getSettings().setLoadWithOverviewMode(true);
        school.getSettings().setBuiltInZoomControls(true);
        school.getSettings().setDisplayZoomControls(false);
        school.setWebViewClient(new WebViewClient() {
            private boolean accepts(Uri u) { return trusted(u) && HOST.equals(u.getHost()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !accepts(r.getUrl());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return accepts(r.getUrl())?null:denied();
            }
        });
        portal.addView(school,-1,-1);
        local.setVisibility(View.GONE);
        root.addView(portal,-1,-1);
        school.loadUrl(SITE+"xtgl/login_slogin.html");
    }
    private void readList() {
        WebView current = school;
        String script = "(()=>{if(location.origin+location.pathname!=='"+TABLE+"')return '';"+
            "for(const t of document.querySelectorAll('table')){if(!t.getBoundingClientRect().height)continue;"+
            "const rows=Array.from(t.rows);const i=rows.findIndex(r=>/^星期[一二三四五六日]/.test(r.innerText.trim()));"+
            "if(i>=0){const s=rows.slice(i).map(r=>r.innerText).join('\\n');"+
            "if(s.includes('周数')&&s.length<500000)return s;}}return ''})()";
        current.evaluateJavascript(script, json -> {
            if (current!=school) return;
            try {
                Object value = new JSONTokener(json).nextValue();
                if (value instanceof String && !((String)value).isEmpty()) {
                    closePortal();
                    local.evaluateJavascript("importer("+JSONObject.quote((String)value)+")",null);
                    return;
                }
            } catch(Exception ignored) {}
            message("请在个人课表查询中选择学期，查询后切到「列表」再读取");
        });
    }
    private void closePortal() {
        if(school==null)return;
        root.removeView(portal);
        portal.removeView(school);
        school.stopLoading();
        school.destroy();
        school=null;
        CookieManager.getInstance().removeAllCookies(null);
        local.setVisibility(View.VISIBLE);
    }
    @Override public void onBackPressed() {
        if(school!=null) {closePortal();return;}
        local.evaluateJavascript("(()=>{const d=document.querySelector('dialog');if(d.open){d.close();return true}return false})()",
                result -> {if(!"true".equals(result))moveTaskToBack(true);});
    }
    @Override protected void onDestroy() {
        closePortal();
        root.removeView(local);
        local.destroy();
        super.onDestroy();
    }
}

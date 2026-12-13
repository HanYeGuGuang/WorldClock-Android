package com.hanyeguguang.worldclock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;

/**
 * 检查更新:读取 version.json,与当前版本比较。无第三方依赖。
 *
 * 支持两种数据源:① 自己的 version.json;② GitHub Releases 接口
 *   https://api.github.com/repos/用户/仓库/releases/latest(tag_name=版本号,body=更新说明,html_url=下载页)
 *
 * version.json 示例:
 * {
 *   "version": "1.2",
 *   "notes": "更新说明",
 *   "url": "https://example.com/download",          // 通用下载页
 *   "android": "https://example.com/WorldClock.apk"  // 可选:Android 专用下载地址(优先)
 * }
 */
public final class UpdateChecker {

    /** 更新地址(version.json 的链接)。用 set_update_url.py 替换这个占位符。 */
    public static final String UPDATE_URL = "https://api.github.com/repos/HanYeGuGuang/WorldClock-Android/releases/latest";

    /** 远端版本信息 */
    public static final class Info {
        public final String version, notes, url;

        Info(String version, String notes, String url) {
            this.version = version;
            this.notes = notes == null ? "" : notes;
            this.url = url == null ? "" : url;
        }
    }

    private UpdateChecker() {}

    public static boolean isConfigured(String url) {
        return url != null && (url.startsWith("https://") || url.startsWith("http://"));
    }

    /** 显示用:去掉前导 v(GitHub 的 tag 常写作 v1.2,界面里统一加 "v" 前缀)。 */
    public static String display(String v) {
        return v != null && (v.startsWith("v") || v.startsWith("V")) ? v.substring(1) : v;
    }

    /** 只允许打开 http(s) 链接,防止 version.json 里放 file:、intent: 等危险协议。 */
    public static boolean isSafeLink(String url) {
        return url != null && (url.startsWith("https://") || url.startsWith("http://"));
    }

    /** 阻塞网络请求,请在后台线程调用。任何失败(超时/404/内容不完整)都抛 IOException。 */
    public static Info fetch(String urlStr) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            c.setConnectTimeout(6000);
            c.setReadTimeout(6000);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", "WorldClock-Android");
            c.setRequestProperty("Cache-Control", "no-cache");
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0) {
                    buf.write(b, 0, n);
                    if (buf.size() > 524288) throw new IOException("响应过大");
                }
            }
            String body = new String(buf.toByteArray(), Charset.forName("UTF-8"));
            if (!jsonComplete(body)) throw new IOException("内容不完整");
            String version = jsonStr(body, "version");
            if (version == null) version = jsonStr(body, "tag_name");      // GitHub Releases 接口
            if (version == null || version.isEmpty()) throw new IOException("缺少 version/tag_name 字段");
            String link = jsonStr(body, "android");
            if (link == null) link = jsonStr(body, "html_url");            // GitHub 发布页(注意:GitHub 的 url 字段是接口地址,不能用)
            if (link == null) link = jsonStr(body, "url");                 // 自建 version.json 的通用下载页
            String notes = jsonStr(body, "notes");
            if (notes == null) notes = jsonStr(body, "body");
            return new Info(version, notes, link);
        } finally {
            c.disconnect();
        }
    }

    /** 点分数字版本比较("1.10" > "1.9",忽略前导 v);remote 比 local 新返回 true。 */
    public static boolean isNewer(String remote, String local) {
        int[] a = parse(remote), b = parse(local);
        for (int i = 0; i < 4; i++) {
            if (a[i] != b[i]) return a[i] > b[i];
        }
        return false;
    }

    private static int[] parse(String v) {
        int[] r = new int[4];
        if (v == null) return r;
        int i = 0, n = v.length();
        if (i < n && (v.charAt(i) == 'v' || v.charAt(i) == 'V')) i++;
        for (int k = 0; k < 4; k++) {
            long x = 0;
            while (i < n && v.charAt(i) >= '0' && v.charAt(i) <= '9') {
                x = Math.min(x * 10 + (v.charAt(i) - '0'), Integer.MAX_VALUE);
                i++;
            }
            r[k] = (int) x;
            if (i < n && v.charAt(i) == '.') i++;
        }
        return r;
    }

    // ---------- 极简 JSON(只取字符串字段,忽略嵌套层级) ----------

    /** 最后一个非空白字符必须是 '}',防止下载到一半的内容。 */
    static boolean jsonComplete(String s) {
        int e = s.length();
        while (e > 0 && isWs(s.charAt(e - 1))) e--;
        return e > 0 && s.charAt(e - 1) == '}';
    }

    private static boolean isWs(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

    /** 按"键"取字符串值;只匹配真正的键,不会误匹配值里的文字。找不到、非字符串或被截断返回 null。 */
    static String jsonStr(String s, String key) {
        int i = 0, n = s.length();
        while (i < n) {
            if (s.charAt(i) != '"') { i++; continue; }
            int st = ++i;
            while (i < n && s.charAt(i) != '"') {
                if (s.charAt(i) == '\\' && i + 1 < n) i++;
                i++;
            }
            if (i >= n) return null;
            int en = i++;
            int q = i;
            while (q < n && isWs(s.charAt(q))) q++;
            if (q >= n || s.charAt(q) != ':' || !s.substring(st, en).equals(key)) continue;
            q++;
            while (q < n && isWs(s.charAt(q))) q++;
            if (q >= n || s.charAt(q) != '"') return null;
            q++;
            StringBuilder sb = new StringBuilder();
            while (q < n && s.charAt(q) != '"') {
                char c = s.charAt(q++);
                if (c != '\\') { sb.append(c); continue; }
                if (q >= n) return null;
                c = s.charAt(q++);
                switch (c) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case 'u':
                        if (q + 4 > n) return null;
                        try {
                            sb.append((char) Integer.parseInt(s.substring(q, q + 4), 16));
                        } catch (NumberFormatException e) {
                            return null;
                        }
                        q += 4;
                        break;
                    default: sb.append(c);
                }
            }
            return q < n ? sb.toString() : null;   // 没有结尾引号:内容被截断
        }
        return null;
    }
}

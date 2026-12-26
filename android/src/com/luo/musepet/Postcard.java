package com.luo.musepet;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 离线明信片：把「外出名片」编成一段口令，朋友复制过去就能看，不需要联网、
 * 不经过任何服务器。纯逻辑，不依赖 Android，可以直接单测。
 *
 * <p>格式：{@code MPC1.<base64>}，base64 里是 URL 编码后的五行
 * （名字 / 一句话 / 标签（逗号分隔）/ 生成时间）。任何一步不合规就返回 null，
 * 不猜、不兜底，避免把乱七八糟的文本当成名片。
 */
public final class Postcard {
    public static final String PREFIX = "MPC1.";
    public static final int NAME_MAX = 24;
    public static final int LINE_MAX = 60;
    public static final int TAG_MAX = 12;
    public static final int TAGS_MAX = 3;
    /** 口令整体长度上限，防止有人塞一大坨东西进来。 */
    public static final int CODE_MAX = 1200;

    public final String name;
    public final String line;
    public final List<String> tags;
    public final long at;

    private Postcard(String name, String line, List<String> tags, long at) {
        this.name = name;
        this.line = line;
        this.tags = tags;
        this.at = at;
    }

    /** 造一张名片；字段先裁剪到上限。 */
    public static Postcard of(String name, String line, List<String> tags, long at) {
        String n = trim(name, NAME_MAX);
        if (n.isEmpty()) return null;
        String l = trim(line, LINE_MAX);
        List<String> t = new ArrayList<>();
        if (tags != null) {
            for (String tag : tags) {
                String v = trim(tag, TAG_MAX);
                if (!v.isEmpty()) t.add(v);
                if (t.size() >= TAGS_MAX) break;
            }
        }
        return new Postcard(n, l, t, at);
    }

    /** 名片正文的五行（名字 / 一句话 / 标签 / 标签数校验位 / 时间）。 */
    private String payload() {
        StringBuilder sb = new StringBuilder();
        sb.append(name).append('\n');
        sb.append(line).append('\n');
        sb.append(tags.size() == 0 ? "" : join(tags)).append('\n');
        sb.append(tags.size()).append('\n');   // 标签个数的显式校验位
        sb.append(at);
        return sb.toString();
    }

    /** 内容指纹：对正文做 SHA-256，取前 10 位十六进制。给收的人核对没被改过。 */
    public String fingerprint() {
        return fingerprintOf(payload());
    }

    static String fingerprintOf(String payload) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(payload.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 5; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public String encode() {
        String body = payload();
        try {
            String payload = URLEncoder.encode(body + "\n" + fingerprintOf(body), "UTF-8");
            return PREFIX + Base64.getEncoder().encodeToString(payload.getBytes("UTF-8"));
        } catch (UnsupportedEncodingException e) {
            return "";
        }
    }

    /** 解析一段口令；不合规返回 null。 */
    public static Postcard decode(String code) {
        if (code == null) return null;
        String c = code.trim();
        if (c.length() > CODE_MAX || !c.startsWith(PREFIX)) return null;
        try {
            String payload = new String(Base64.getDecoder().decode(c.substring(PREFIX.length())), "UTF-8");
            String plain = URLDecoder.decode(payload, "UTF-8");
            String[] parts = plain.split("\n", -1);
            if (parts.length != 5 && parts.length != 6) return null;
            if (parts.length == 6) {
                // 带指纹：前五行重算一遍，对不上就当被改过
                String body = String.join("\n", java.util.Arrays.copyOf(parts, 5));
                if (!fingerprintOf(body).equals(parts[5])) return null;
            }
            int declared = Integer.parseInt(parts[3]);
            List<String> tags = new ArrayList<>();
            if (!parts[2].isEmpty()) {
                for (String tag : parts[2].split(",")) {
                    String v = trim(tag, TAG_MAX);
                    if (!v.isEmpty()) tags.add(v);
                }
            }
            if (declared != tags.size()) return null;   // 截断/篡改能被这里挡住
            long at = Long.parseLong(parts[4]);
            return of(parts[0], parts[1], tags, at);
        } catch (Exception e) {
            return null;
        }
    }

    private static String join(List<String> tags) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(tags.get(i));
        }
        return sb.toString();
    }

    /** 去首尾空白、把换行压成空格、按字符（不是字节）截断。 */
    static String trim(String v, int max) {
        if (v == null) return "";
        String t = v.replace("\r", " ").replace("\n", " ").replaceAll("\\s+", " ").trim();
        if (t.codePointCount(0, t.length()) <= max) return t;
        int end = t.offsetByCodePoints(0, max);
        return t.substring(0, end);
    }
}

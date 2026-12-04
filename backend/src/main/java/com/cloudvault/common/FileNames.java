package com.cloudvault.common;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Filename sanitisation and content-type detection. Never trust browser MIME type or filename. */
public final class FileNames {
    private FileNames() {}

    private static final Map<String, String> EXT_MIME = Map.ofEntries(
            Map.entry("pdf", "application/pdf"), Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"), Map.entry("gif", "image/gif"), Map.entry("webp", "image/webp"),
            Map.entry("svg", "image/svg+xml"), Map.entry("txt", "text/plain"), Map.entry("csv", "text/csv"),
            Map.entry("md", "text/markdown"), Map.entry("json", "application/json"), Map.entry("html", "text/html"),
            Map.entry("htm", "text/html"), Map.entry("zip", "application/zip"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("doc", "application/msword"), Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("mp4", "video/mp4"), Map.entry("mov", "video/quicktime"), Map.entry("mp3", "audio/mpeg"),
            Map.entry("wav", "audio/wav"), Map.entry("exe", "application/x-msdownload"));

    /** Types that may be rendered inline for preview. Everything else is forced to download. */
    public static final Set<String> INLINE_SAFE = Set.of(
            "application/pdf", "image/png", "image/jpeg", "image/gif", "image/webp", "text/plain",
            "video/mp4", "audio/mpeg");

    private static final Set<String> EXECUTABLE_EXT = Set.of(
            "exe", "dll", "bat", "cmd", "com", "msi", "scr", "ps1", "vbs", "js", "jar", "sh", "apk");

    public static String sanitize(String name) {
        if (name == null) throw ApiException.badRequest("INVALID_NAME", "Name is required");
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);                    // drop any path component (path traversal)
        n = n.replaceAll("[\\p{Cntrl}<>:\"|?*]", "_").strip();     // control + reserved characters
        while (n.startsWith(".")) n = n.substring(1);              // no hidden / relative names
        if (n.isBlank()) throw ApiException.badRequest("INVALID_NAME", "Name is not valid");
        if (n.length() > 255) {
            String ext = extension(n);
            n = n.substring(0, 250 - Math.min(ext.length(), 10)) + (ext.isEmpty() ? "" : "." + ext);
        }
        return n;
    }

    public static String extension(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    public static String mimeFromExtension(String name) {
        return EXT_MIME.getOrDefault(extension(name), "application/octet-stream");
    }

    public static boolean isExecutableName(String name) {
        return EXECUTABLE_EXT.contains(extension(name));
    }

    /** Detect type from content signature (magic bytes). Returns null when unknown. */
    public static String sniff(byte[] head) {
        if (head == null || head.length < 4) return null;
        if (startsWith(head, "%PDF")) return "application/pdf";
        if ((head[0] & 0xFF) == 0x89 && startsWith(head, 1, "PNG")) return "image/png";
        if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (startsWith(head, "GIF8")) return "image/gif";
        if (startsWith(head, "RIFF") && head.length >= 12 && startsWith(head, 8, "WEBP")) return "image/webp";
        if (startsWith(head, "PK\u0003\u0004")) return "application/zip";
        if (startsWith(head, "MZ")) return "application/x-msdownload";
        if ((head[0] & 0xFF) == 0x7F && startsWith(head, 1, "ELF")) return "application/x-executable";
        if (head.length >= 8 && startsWith(head, 4, "ftyp")) return "video/mp4";
        if (startsWith(head, "ID3")) return "audio/mpeg";
        return null;
    }

    /** Reconcile declared extension with detected content. */
    public static String resolveMime(String fileName, byte[] head) {
        String byExt = mimeFromExtension(fileName);
        String sniffed = sniff(head);
        if (sniffed == null) return byExt;
        // Office documents are ZIP containers; keep the precise extension type.
        if (sniffed.equals("application/zip") && byExt.startsWith("application/vnd.openxmlformats")) return byExt;
        return sniffed;
    }

    private static boolean startsWith(byte[] data, String prefix) {
        return startsWith(data, 0, prefix);
    }

    private static boolean startsWith(byte[] data, int offset, String prefix) {
        if (data.length < offset + prefix.length()) return false;
        for (int i = 0; i < prefix.length(); i++) {
            if (data[offset + i] != (byte) prefix.charAt(i)) return false;
        }
        return true;
    }
}

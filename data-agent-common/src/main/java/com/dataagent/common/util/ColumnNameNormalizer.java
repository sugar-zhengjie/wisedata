package com.dataagent.common.util;

import com.dataagent.common.exception.BizException;
import net.sourceforge.pinyin4j.PinyinHelper;
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType;
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat;
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType;
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType;
import net.sourceforge.pinyin4j.format.exception.BadHanyuPinyinOutputFormatCombination;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 将导入列别名转换为数据库合法物理列名。
 */
public final class ColumnNameNormalizer {

    private static final int MAX_LENGTH = 64;
    private static final HanyuPinyinOutputFormat PINYIN_FORMAT = new HanyuPinyinOutputFormat();

    static {
        PINYIN_FORMAT.setCaseType(HanyuPinyinCaseType.LOWERCASE);
        PINYIN_FORMAT.setToneType(HanyuPinyinToneType.WITHOUT_TONE);
        PINYIN_FORMAT.setVCharType(HanyuPinyinVCharType.WITH_V);
    }

    private ColumnNameNormalizer() {
    }

    /**
     * 列别名与物理列名映射。
     *
     * @param alias        导入时的原始列名
     * @param physicalName 数仓物理列名
     */
    public record ColumnMapping(String alias, String physicalName) {
    }

    /**
     * 将单个列别名转换为物理列名。
     *
     * @param alias 导入列名
     * @return 物理列名
     */
    public static String toPhysicalName(String alias) {
        if (alias == null || alias.isBlank()) {
            throw new BizException("column alias is required");
        }
        String trimmed = alias.trim();
        StringBuilder sb = new StringBuilder();
        SegmentKind lastKind = null;
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (isAsciiLetter(ch)) {
                appendSegment(sb, SegmentKind.LETTER, lastKind);
                sb.append(Character.toLowerCase(ch));
                lastKind = SegmentKind.LETTER;
            } else if (Character.isDigit(ch)) {
                appendSegment(sb, SegmentKind.DIGIT, lastKind);
                sb.append(ch);
                lastKind = SegmentKind.DIGIT;
            } else if (isCjk(ch)) {
                String pinyin = toPinyin(ch);
                if (pinyin != null && !pinyin.isBlank()) {
                    appendSegment(sb, SegmentKind.PINYIN, lastKind);
                    sb.append(pinyin);
                    lastKind = SegmentKind.PINYIN;
                }
            } else if (isSeparator(ch)) {
                appendUnderscore(sb);
                lastKind = null;
            } else {
                appendUnderscore(sb);
                lastKind = null;
            }
        }
        String normalized = collapseUnderscores(sb.toString());
        if (normalized.isEmpty()) {
            normalized = "col_" + shortHash(trimmed);
        }
        if (!Character.isLetter(normalized.charAt(0)) && normalized.charAt(0) != '_') {
            normalized = "col_" + normalized;
        }
        if (normalized.length() > MAX_LENGTH) {
            normalized = normalized.substring(0, MAX_LENGTH).replaceAll("_+$", "");
        }
        if (normalized.isEmpty()) {
            normalized = "col_" + shortHash(trimmed);
        }
        return normalized;
    }

    /**
     * 批量将列别名映射为唯一物理列名。
     *
     * @param aliases 导入列名列表（顺序与文件列一致）
     * @return 映射列表
     */
    public static List<ColumnMapping> mapAliases(List<String> aliases) {
        if (aliases == null || aliases.isEmpty()) {
            throw new BizException("column aliases required");
        }
        List<ColumnMapping> mappings = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        for (String alias : aliases) {
            String base = toPhysicalName(alias);
            String physical = base;
            int suffix = 2;
            while (!used.add(physical)) {
                String suffixText = "_" + suffix++;
                int maxBaseLen = Math.max(1, MAX_LENGTH - suffixText.length());
                physical = base.substring(0, Math.min(base.length(), maxBaseLen)) + suffixText;
            }
            mappings.add(new ColumnMapping(alias, physical));
        }
        return mappings;
    }

    private enum SegmentKind {
        LETTER, DIGIT, PINYIN
    }

    private static void appendSegment(StringBuilder sb, SegmentKind kind, SegmentKind lastKind) {
        if (sb.isEmpty() || lastKind == null) {
            return;
        }
        if (lastKind != kind && !(lastKind == SegmentKind.LETTER && kind == SegmentKind.DIGIT)) {
            appendUnderscore(sb);
        }
    }

    private static void appendUnderscore(StringBuilder sb) {
        if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '_') {
            sb.append('_');
        }
    }

    private static String collapseUnderscores(String value) {
        return value.replaceAll("_+", "_").replaceAll("^_|_$", "");
    }

    private static boolean isAsciiLetter(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
    }

    private static boolean isCjk(char ch) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(ch);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS;
    }

    private static boolean isSeparator(char ch) {
        return Character.isWhitespace(ch)
                || ch == '-' || ch == '.' || ch == '/' || ch == '\\'
                || ch == '(' || ch == ')' || ch == '[' || ch == ']'
                || ch == '（' || ch == '）' || ch == '【' || ch == '】'
                || ch == ',' || ch == ';' || ch == ':';
    }

    private static String toPinyin(char ch) {
        try {
            String[] pinyinArray = PinyinHelper.toHanyuPinyinStringArray(ch, PINYIN_FORMAT);
            if (pinyinArray != null && pinyinArray.length > 0) {
                return pinyinArray[0];
            }
        } catch (BadHanyuPinyinOutputFormatCombination ignored) {
            // fall through
        }
        return null;
    }

    private static String shortHash(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                hex.append(String.format("%02x", bytes[i]));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}

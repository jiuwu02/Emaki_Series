package emaki.jiuwu.craft.chat.filter;

import java.util.HashMap;
import java.util.Map;

public final class TextNormalizer {

    private static final Map<Character, Character> GLYPH_MAP = new HashMap<>();

    static {
        putGlyph("儍", '傻');
        putGlyph("嗶", '哔');
        putGlyph("罵", '骂');
        putGlyph("滾", '滚');
        putGlyph("腦", '脑');
        putGlyph("殘", '残');
        putGlyph("廢", '废');
        putGlyph("賤", '贱');
        putGlyph("豬", '猪');
        putGlyph("殺", '杀');
        putGlyph("屍", '尸');
        putGlyph("幹", '干');
        putGlyph("媽", '妈');
        putGlyph("孃", '娘');
        putGlyph("渾", '浑');
        putGlyph("癡", '痴');
        putGlyph("惷", '蠢');
        putGlyph("衝", '冲');
        putGlyph("擊", '击');
        putGlyph("斃", '毙');
        putGlyph("違", '违');
        putGlyph("詞", '词');
        putGlyph("測", '测');
        putGlyph("試", '试');
        putGlyph("樣", '样');
        putGlyph("臟", '脏');
        putGlyph("話", '话');
    }

    private static void putGlyph(String variants, char canonical) {
        for (int index = 0; index < variants.length(); index++) {
            GLYPH_MAP.put(variants.charAt(index), canonical);
        }
    }

    private final boolean enabled;

    public TextNormalizer(boolean enabled) {
        this.enabled = enabled;
    }

    public String normalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder step1 = new StringBuilder(text.length());
        int index = 0;
        while (index < text.length()) {
            char character = text.charAt(index);
            if (character == '\u00A7' && index + 1 < text.length()) {
                index += 2;
                continue;
            }
            if (isZeroWidthOrControl(character)) {
                index++;
                continue;
            }
            step1.append(character);
            index++;
        }
        if (!enabled) {
            return step1.toString().toLowerCase(java.util.Locale.ROOT);
        }
        StringBuilder result = new StringBuilder(step1.length());
        for (int position = 0; position < step1.length(); position++) {
            char character = step1.charAt(position);
            char half = toHalfWidth(character);
            char canonical = GLYPH_MAP.getOrDefault(half, half);
            if (isSeparator(canonical)) {
                continue;
            }
            char lower = Character.toLowerCase(canonical);
            if (result.isEmpty() || result.charAt(result.length() - 1) != lower) {
                result.append(lower);
            }
        }
        return result.toString();
    }

    private static boolean isZeroWidthOrControl(char character) {
        return character == '\u200B' || character == '\u200C' || character == '\u200D'
                || character == '\u200E' || character == '\u200F' || character == '\uFEFF'
                || character == '\u2060' || character == '\u00AD'
                || (character < 0x20 && character != '\n') || character == '\u007F';
    }

    private static char toHalfWidth(char character) {
        if (character == '\u3000') {
            return ' ';
        }
        if (character >= '\uFF01' && character <= '\uFF5E') {
            return (char) (character - 0xFEE0);
        }
        return character;
    }

    private static boolean isSeparator(char character) {
        if (Character.isLetterOrDigit(character)) {
            return false;
        }
        return character < 0x4E00 || character > 0x9FFF;
    }
}

package app.template.extension.youtube.patches;

final class CategoryColors {
    private CategoryColors() {}

    static int parse(String value) {
        if (value == null || !value.matches("#[0-9a-fA-F]{6}")) return 0;
        return 0xFF000000 | Integer.parseInt(value.substring(1), 16);
    }

    // Zero is reserved for the original style. Custom backgrounds are always opaque.
    static int foreground(int background) {
        final double luminance = 0.2126 * linear(background >> 16)
                + 0.7152 * linear(background >> 8)
                + 0.0722 * linear(background);
        // The two contrast ratios are equal at L + 0.05 = sqrt(1.05 * 0.05).
        return luminance + 0.05 >= Math.sqrt(1.05 * 0.05) ? 0xFF000000 : 0xFFFFFFFF;
    }

    private static double linear(int component) {
        final double value = (component & 0xFF) / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
}

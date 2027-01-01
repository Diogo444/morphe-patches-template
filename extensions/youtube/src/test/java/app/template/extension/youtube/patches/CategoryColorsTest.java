package app.template.extension.youtube.patches;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CategoryColorsTest {
    @Test
    public void acceptsOnlyOpaqueRgb() {
        assertEquals(0xFF000000, CategoryColors.parse("#000000"));
        assertEquals(0xFF12ABCD, CategoryColors.parse("#12aBcD"));
        for (String invalid : new String[]{null, "", "#FFF", "#00FFFFFF", "#12345G", "123456"}) {
            assertEquals(0, CategoryColors.parse(invalid));
        }
    }

    @Test
    public void choosesReadableForeground() {
        assertEquals(0xFFFFFFFF, CategoryColors.foreground(0xFF000000));
        assertEquals(0xFF000000, CategoryColors.foreground(0xFFFFFFFF));
        assertEquals(0xFFFFFFFF, CategoryColors.foreground(0xFF757575));
        assertEquals(0xFF000000, CategoryColors.foreground(0xFF767676));
        for (int red = 0; red <= 255; red += 15) {
            for (int green = 0; green <= 255; green += 15) {
                for (int blue = 0; blue <= 255; blue += 15) {
                    int color = 0xFF000000 | red << 16 | green << 8 | blue;
                    double luminance = 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue);
                    double ratio = CategoryColors.foreground(color) == 0xFF000000
                            ? (luminance + 0.05) / 0.05 : 1.05 / (luminance + 0.05);
                    assertTrue(ratio >= 4.5);
                }
            }
        }
    }

    private static double linear(int value) {
        return value <= 10 ? value / 3294.6 : Math.pow((value + 14.025) / 269.025, 2.4);
    }
}

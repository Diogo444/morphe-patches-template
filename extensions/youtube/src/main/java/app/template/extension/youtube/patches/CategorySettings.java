package app.template.extension.youtube.patches;

import java.util.Locale;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.StringSetting;

/** Loaded only by the official YouTube add-on manager. */
public final class CategorySettings implements CustomCategoryColorsPatch.Settings {
    private final BooleanSetting useNormal;
    private final BooleanSetting useSelected;
    private final StringSetting normalColor;
    private final StringSetting selectedColor;

    private CategorySettings(int normal, int selected) {
        useNormal = new BooleanSetting("morphe_template_category_unselected_enabled", normal != 0);
        useSelected = new BooleanSetting("morphe_template_category_selected_enabled", selected != 0);
        normalColor = new StringSetting("morphe_template_category_unselected_color", hex(normal, 0x1565C0));
        selectedColor = new StringSetting("morphe_template_category_selected_color", hex(selected, 0x6A1B9A));
    }

    private static String hex(int color, int fallback) {
        return String.format(Locale.ROOT, "#%06X", color == 0 ? fallback : color & 0xFFFFFF);
    }

    public static void register(int normal, int selected) {
        CustomCategoryColorsPatch.settings = new CategorySettings(normal, selected);
    }

    @Override
    public int color(boolean selected) {
        if (selected) return useSelected.get() ? CategoryColors.parse(selectedColor.get()) : 0;
        return useNormal.get() ? CategoryColors.parse(normalColor.get()) : 0;
    }
}

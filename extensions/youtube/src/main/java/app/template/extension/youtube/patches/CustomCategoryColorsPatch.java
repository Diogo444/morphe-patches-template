package app.template.extension.youtube.patches;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Checkable;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Observes the native Home filter bar while its browse page is active. */
public final class CustomCategoryColorsPatch implements ViewTreeObserver.OnPreDrawListener {
    private static final String TAG = "CategoryColors";
    private static final String HOME_BROWSE_ID = "FEwhat_to_watch";
    private static WeakReference<CustomCategoryColorsPatch> current = new WeakReference<>(null);

    private final Activity activity;
    private final int barId;
    private int normalColor;
    private int selectedColor;
    private boolean home;
    private View bar;
    private final Map<TextView, Style> styled = new HashMap<>();
    private final ArrayList<TextView> labels = new ArrayList<>();
    private ViewTreeObserver observer;
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener;

    private CustomCategoryColorsPatch(Activity activity, int normalColor, int selectedColor) {
        this.activity = activity;
        this.normalColor = normalColor;
        this.selectedColor = selectedColor;
        barId = activity.getResources().getIdentifier("filter_bar", "id", activity.getPackageName());
        layoutListener = () -> bar = activity.findViewById(barId);
    }

    public static void install(Activity activity, int normalColor, int selectedColor) {
        try {
            CustomCategoryColorsPatch previous = current.get();
            if (previous != null) previous.stop();
            CustomCategoryColorsPatch patch = new CustomCategoryColorsPatch(activity, normalColor, selectedColor);
            // The activity owns the listener even before the first browse endpoint arrives.
            activity.getApplication().registerActivityLifecycleCallbacks(new CategoryLifecycle(activity, patch));
            current = new WeakReference<>(patch);
        } catch (RuntimeException ex) {
            Log.e(TAG, "install failure", ex);
        }
    }

    public static void onSearch() {
        onBrowseId(null);
    }

    public static void onBrowseId(String browseId) {
        CustomCategoryColorsPatch patch = current.get();
        if (patch == null) return;
        try {
            patch.home = HOME_BROWSE_ID.equals(browseId);
            patch.refresh();
        } catch (RuntimeException ex) {
            Log.e(TAG, "onBrowseId failure", ex);
        }
    }

    void refresh() {
        if (settings != null) {
            normalColor = settings.color(false);
            selectedColor = settings.color(true);
        }
        if (!home || barId == 0 || (normalColor == 0 && selectedColor == 0)) {
            stop();
            return;
        }
        if (observer != null && observer.isAlive()) return;
        observer = activity.getWindow().getDecorView().getViewTreeObserver();
        observer.addOnGlobalLayoutListener(layoutListener);
        layoutListener.onGlobalLayout();
        observer.addOnPreDrawListener(this);
    }

    void stop() {
        if (observer != null && observer.isAlive()) {
            observer.removeOnGlobalLayoutListener(layoutListener);
            observer.removeOnPreDrawListener(this);
        }
        observer = null;
        bar = null;
        restoreAll();
    }

    @Override
    public boolean onPreDraw() {
        try {
            if (bar != null && bar.isShown()) update(bar);
            else restoreAll();
        } catch (RuntimeException ex) {
            Log.e(TAG, "onPreDraw failure", ex);
            stop();
        }
        return true;
    }

    private void update(View bar) {
        labels.clear();
        collectLabels(bar);
        // Skip unknown layouts and bars where the selection is not exposed by native views.
        int selectedCount = 0;
        for (TextView label : labels) {
            if (isSelected(label)) selectedCount++;
        }
        if (selectedCount != 1 || labels.size() < 2) {
            restoreAll();
            return;
        }

        // A recycled view may have received a new background or moved to another container.
        for (var iterator = styled.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            TextView label = entry.getKey();
            Style style = entry.getValue();
            if (labels.contains(label) && style.matches(label, colorFor(label))) continue;
            style.restore(label);
            iterator.remove();
        }
        for (TextView label : labels) {
            final int color = colorFor(label);
            if (color == 0 || styled.containsKey(label)) continue;
            Drawable background = label.getBackground();
            Drawable.ConstantState state = background.getConstantState();
            if (state == null) continue;
            Drawable tinted = state.newDrawable(label.getResources()).mutate();
            tinted.setTint(color);
            Style style = new Style(label, tinted, color);
            styled.put(label, style);
            label.setBackground(tinted);
            label.setTextColor(style.foreground);
        }
    }

    private void collectLabels(View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView label && label.isClickable() && label.getBackground() != null
                && label.getText().length() != 0) {
            labels.add(label);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collectLabels(group.getChildAt(i));
        }
    }

    private static boolean isSelected(TextView label) {
        return label instanceof Checkable checkable ? checkable.isChecked() : label.isSelected();
    }

    private int colorFor(TextView label) {
        if (!label.isEnabled() || label.isPressed() || label.isFocused()) return 0;
        return isSelected(label) ? selectedColor : normalColor;
    }

    private void restoreAll() {
        styled.forEach((label, style) -> style.restore(label));
        styled.clear();
        labels.clear();
    }

    interface Settings {
        int color(boolean selected);
    }

    static Settings settings;

    private static final class Style {
        private final Drawable original;
        private final ColorStateList originalText;
        private final Drawable tinted;
        private final int color;
        private final int foreground;

        Style(TextView label, Drawable tinted, int color) {
            original = label.getBackground();
            originalText = label.getTextColors();
            this.tinted = tinted;
            this.color = color;
            foreground = CategoryColors.foreground(color);
        }

        boolean matches(TextView label, int color) {
            return this.color == color && label.getBackground() == tinted
                    && label.getCurrentTextColor() == foreground;
        }

        void restore(TextView label) {
            if (label.getBackground() == tinted) label.setBackground(original);
            if (label.getCurrentTextColor() == foreground) {
                label.setTextColor(originalText);
            }
        }
    }
}

package app.template.extension.youtube.patches;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

final class CategoryLifecycle implements Application.ActivityLifecycleCallbacks {
    private final Activity owner;
    private final CustomCategoryColorsPatch patch;

    CategoryLifecycle(Activity owner, CustomCategoryColorsPatch patch) {
        this.owner = owner;
        this.patch = patch;
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityResumed(Activity activity) {
        if (activity == owner) patch.refresh();
    }
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}

    @Override
    public void onActivityDestroyed(Activity activity) {
        if (activity != owner) return;
        activity.getApplication().unregisterActivityLifecycleCallbacks(this);
        patch.stop();
    }
}

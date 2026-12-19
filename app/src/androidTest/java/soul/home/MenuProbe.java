package soul.home;

import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.widget.Button;

/** A disposable app which can change its launcher component while Soul is stopped. */
public final class MenuProbe extends android.app.Activity {
    @Override protected void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        ComponentName original = new ComponentName(this, "soul.home.ProbeOriginal");
        ComponentName alternate = new ComponentName(this, "soul.home.ProbeAlternate");
        PackageManager pm = getPackageManager();
        boolean second = pm.getComponentEnabledSetting(alternate) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(second ? "Opened alternate" : "Opened original");
        button.setOnClickListener(v -> {
            pm.setComponentEnabledSetting(second ? original : alternate,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(second ? alternate : original,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            button.setText("Switched");
            button.setEnabled(false);
        });
        setContentView(button);
    }
}

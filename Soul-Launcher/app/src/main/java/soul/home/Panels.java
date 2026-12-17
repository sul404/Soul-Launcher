package soul.home;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

public final class Panels extends AccessibilityService {
    private static Panels active;
    @Override protected void onServiceConnected(){ active=this; }
    @Override public void onDestroy(){ if(active==this)active=null; super.onDestroy(); }
    @Override public void onInterrupt(){}
    @Override public void onAccessibilityEvent(AccessibilityEvent ignored){}
    static boolean show(boolean quick){
        return active!=null && active.performGlobalAction(quick?GLOBAL_ACTION_QUICK_SETTINGS:GLOBAL_ACTION_NOTIFICATIONS);
    }
}

package soul.home;

/** A non-system launch target in the disposable instrumentation APK only. */
public final class MenuProbe extends android.app.Activity {
    @Override protected void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        finish();
    }
}

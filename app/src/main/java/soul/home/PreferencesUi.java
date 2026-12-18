package soul.home;

import android.appwidget.AppWidgetHostView;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import soul.home.SettingsUi.Page;

/** Optional behavior is configured here. All controls write through to the live host. */
final class PreferencesUi {
    private final Home home;
    private final HomeUi ui;
    PreferencesUi(Home home) {
        this.home = home;
        ui = home.ui;
    }

    private String tr(String ar, String en) { return home.tr(ar, en); }
    private String[] labels(String ar, String en) { return tr(ar, en).split("\\|"); }

    void preview(LinearLayout body, boolean edit) {
        LinearLayout card = ui.line(false);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPaddingRelative(home.d(18),home.d(12),home.d(14),home.d(12));
        card.setBackground(ui.box(ui.key, 24));
        LinearLayout text = ui.line(true);
        text.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        text.setPaddingRelative(0,0,home.d(10),0);
        text.addView(ui.label(tr("الشاشة الرئيسية", "Home screen"), 14, ui.muted));
        TextView value = ui.label(home.settings.dimensionsText(), 20, ui.ink);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        value.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        text.addView(value, -2, -2);
        ui.space(text, 9);
        if (edit) text.addView(ui.button(tr("تعديل الشبكة", "Edit grid"), home.settings::gridMenu, true), home.d(128), home.d(48));
        else text.addView(ui.label(tr("صفحة ", "Page ") + (home.page+1) + " / " + home.pages, 14, ui.muted));
        card.addView(text, new LinearLayout.LayoutParams(0,-2,1));
        GridPreview picture = new GridPreview(home);
        card.addView(picture, home.d(78), home.d(112));
        if (edit) {
            card.setOnClickListener(v -> home.settings.gridMenu());
        } else {
            home.settings.updateSample = () -> {
                value.setText(home.settings.dimensionsText());
                picture.invalidate();
            };
        }
        body.addView(card,-1,-2);
        ui.space(body,10);
    }

    void choice(LinearLayout body, String name, String key, int fallback, String[] options, Runnable apply) {
        ui.section(body, name);
        LinearLayout group = ui.line(false);
        group.setBaselineAligned(false);
        group.setBackground(ui.box(ui.key, 18));
        group.setPadding(0, home.d(3), 0, home.d(3));
        Runnable paint = () -> {
            int selected = home.prefs.getInt(key, fallback);
            for (int k=0;k<group.getChildCount();k++) {
                TextView b = (TextView) group.getChildAt(k);
                b.setSelected(k == selected);
                b.setBackground(ui.box(k == selected ? ui.selected : ui.key, 15));
                b.setTextColor(k == selected ? ui.onSelected : ui.ink);
            }
        };
        for (int i=0;i<options.length;i++) {
            int option = i;
            TextView b = ui.button(options[i], () -> {
                if (home.prefs.getInt(key,fallback) == option) return;
                home.prefs.edit().putInt(key,option).apply();
                paint.run();
                apply.run();
            }, false);
            b.setTextSize(14);
            b.setSingleLine(false);
            b.setMaxLines(2);
            b.setMinHeight(home.d(48));
            b.setPadding(home.d(3),home.d(5),home.d(3),home.d(5));
            b.setContentDescription(name + " · " + options[i]);
            ui.equal(group,b,-1);
        }
        paint.run();
        body.addView(group, -1, -2);
        ui.space(body, 8);
    }

    String speed() {
        if (home.grid.reduceMotion) return tr("حركة مخفّفة", "Reduced motion");
        return labels("سريعة|متوازنة|هادئة","Fast|Balanced|Gentle")[home.prefs.getInt("motionSpeed",1)];
    }

    void motion() {
        LinearLayout l = ui.settingsPage(Page.MOTION, tr("الحركة واللمس","Motion & touch"), home.settings::settings);
        choice(l, tr("سرعة الانتقالات","Animation speed"),"motionSpeed",1,
                labels("سريعة|متوازنة|هادئة","Fast|Balanced|Gentle"), home.motion::read);
        ui.toggle(l,R.drawable.ic_swap,tr("تقليل الحركة","Reduce motion"),"reduceMotion",false,home.motion::read);
        ui.toggle(l,R.drawable.ic_hand,tr("استجابة الأيقونة للمس","Press animation"),"pressFeedback",false,home.motion::read);
        ui.toggle(l,R.drawable.ic_clock,tr("معدل تحديث عالٍ أثناء التفاعل","High refresh during interaction"),"boost",false,home.motion::read);
        ui.section(l,tr("يعتمد على الشاشة والنظام ويتوقف عند الخمول. قد يزيد استهلاك البطارية.",
                "Available on supported screens. Returns to system control when idle. May use more battery."));
        choice(l,tr("مدة الضغط المطوّل","Touch and hold"),"holdTime",1,labels("قصيرة|النظام|طويلة","Short|System|Long"),home.motion::read);
        ui.toggle(l,R.drawable.ic_hand,tr("اهتزاز عند السحب والتجميع","Haptic feedback"),"haptics",true,home::refreshGrid);
        ui.section(l,tr("يحترم سول مهلة الضغط المطوّل الممتدة في إعدادات تسهيل الاستخدام.",
                "Extended touch-and-hold delays in Android accessibility settings take priority."));
    }

    void surfaces() {
        LinearLayout l = ui.settingsPage(Page.SURFACES,tr("تفاصيل الشاشة","Home details"),home.settings::settings);
        choice(l,tr("تعتيم خلفية الهاتف","Wallpaper dimming"),"dim",1,labels("بدون|خفيف|داكن","None|Light|Dark"),ui::palette);
        choice(l,tr("مؤشر الصفحات","Page indicator"),"indicator",0,labels("نقاط|رقم|مخفي","Dots|Number|Hidden"),home::updateDots);
        choice(l,tr("إطار الأيقونات","Icon frame"),"frame",0,
                labels("أصلي|مستدير|دائري","Original|Rounded|Circle"),home::refreshGrid);
        ui.toggle(l,R.drawable.ic_palette,tr("أيقونات بتدرج رمادي","Grayscale icons"),"mono",false,home::refreshGrid);
        ui.toggle(l,R.drawable.ic_home_line,tr("خلفية دوك شفافة","Transparent dock"),"clearDock",false,home.board::layoutRail);
        choice(l,tr("أعمدة المجلد","Folder columns"),"folderColumns",1,new String[]{"2","3","4"}, () -> {});
        ui.toggle(l,R.drawable.ic_shapes,tr("تمويه خلف المجلد","Blur behind folders"),"folderBlur",true,() -> {});
        choice(l,tr("استدارة زوايا الودجات","Widget corners"),"radius",1,
                labels("خفيفة|وسط|كبيرة","Subtle|Medium|Round"), () -> {
                    for (AppWidgetHostView v : home.widgets.hosts.values())
                        if (v instanceof WidgetHost.FullView) ((WidgetHost.FullView)v).corners(home.prefs.getInt("radius",1));
                });
    }

    void search() {
        LinearLayout l = ui.settingsPage(Page.SEARCH,tr("البحث والاختصارات","Search & shortcuts"),home.settings::settings);
        ui.toggle(l,R.drawable.ic_search,tr("فتح لوحة المفاتيح تلقائياً","Show keyboard on search"),"autoKeyboard",true,() -> {});
        ui.toggle(l,R.drawable.ic_hand,tr("اختصارات التطبيق عند الضغط المطوّل","App shortcuts on long press"),"shortcuts",false,() -> {});
        ui.section(l,tr("تظهر الاختصارات اللي يوفرها التطبيق إذا كان سول هو المشغّل الافتراضي.",
                "Apps that offer shortcuts can show them when Soul is your default home."));
        ui.toggle(l,R.drawable.ic_search,tr("البحث في الويب إذا ماكو نتيجة","Web search when no apps match"),"webSearch",true,() -> {});
        choice(l,tr("محرك البحث","Search engine"),"engine",0,new String[]{"Google","DuckDuckGo","Bing"}, () -> {});
        ui.section(l,tr("البحث محلي. فقط عند اختيار البحث في الويب يفتح المتصفح. اضغط مطولاً على تطبيق لتثبيته بالبحث أو إضافة اسم بحث.",
                "Search stays local until you choose the web result. Hold a personal app to pin it or add a search alias."));
    }

    void taps() {
        LinearLayout body = ui.settingsPage(Page.TAPS,tr("نقرتان على فراغ","Double-tap empty space"),home.settings::gestures);
        String[] captions = labels("بدون إجراء|بحث|الإشعارات|الأدوات السريعة|إعدادات سول",
                "No action|Search|Notifications|Quick settings|Soul settings");
        int[] modes = {Layout.NONE,Layout.SEARCH,Layout.ALERTS,Layout.QUICK,Layout.SETTINGS};
        for (int n=0;n<modes.length;n++) {
            int mode = modes[n];
            boolean selected = mode == home.prefs.getInt("doubleTap",0);
            ui.row(body,selected ? R.drawable.ic_check : R.drawable.ic_hand,captions[n],null,() -> {
                home.prefs.edit().putInt("doubleTap",mode).apply();
                if ((mode == Layout.ALERTS || mode == Layout.QUICK) && !Panels.connected()) home.settings.panelSettings();
                else home.settings.gestures();
            }).setSelected(selected);
        }
    }
}

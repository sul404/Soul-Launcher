package soul.home;

import android.app.*;
import android.app.role.RoleManager;
import android.app.usage.*;
import android.appwidget.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.text.Collator;
import java.util.*;
import java.util.concurrent.*;
import static soul.home.Layout.*;

public final class Home extends Activity {
    static final int BIND=51, CONFIG=52, USAGE=53, DEFAULT=54;
    SharedPreferences prefs;
    PackageManager pm;
    LauncherApps launcher;
    WidgetHost host;
    AppWidgetManager wm;
    final HashMap<Integer,AppWidgetHostView> hosts=new HashMap<>();
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler handler=new Handler(Looper.getMainLooper());
    final Artwork artwork=new Artwork(handler);
    final LinkedHashSet<Tile> chosen=new LinkedHashSet<>();
    final ArrayList<Tile> dockItems=new ArrayList<>();
    boolean selecting, dockEnabled, labels, dirty=true, loading, firstSetup, sortRequested;
    int placing, iconPercent, dockHeight, dockTop, side, gridLeft, bottomSpace;
    LinearLayout commands;
    FrameLayout desk;
    final int[][] colors={
        {0xff000000,0xff17191c,0xfff4f5f7,0xffb1b5bb,0xffdce1e7,0xff17191c},
        {0xffbfc4cb,0xffe2e5e9,0xff24282d,0xff565d65,0xff24282d,0xfff4f5f7},
        {0xff040711,0xff182338,0xffedf3ff,0xffaabad9,0xff6688bc,0xff071125},
        {0xff062c2d,0xff154343,0xffecfaf8,0xffa4d8d0,0xff79cbbb,0xff092a2a},
        {0xff030303,0xff252525,0xffdfb867,0xffc7a25e,0xffdfb867,0xff101010},
        {0xff13182f,0xff3f2c41,0xfffff2f1,0xffe3bcc9,0xffd4aab7,0xff281c32}
    };
    final String[] tones={"black","silver","ink","aqua","gold","berry"};
    int tone;
    final ArrayList<Tile> items=new ArrayList<>();
    final LinkedHashMap<String,Entry> apps=new LinkedHashMap<>();
    final HashMap<Tile,View> views=new HashMap<>();
    final Set<String> changedPackages=new HashSet<>();
    int failures;
    TextView startup;
    Runnable refreshResults;
    FrameLayout root;
    Board board;
    LinearLayout dots;
    ImageView ghost;
    Dialog sheet;
    boolean ar,light,registered,active,refreshWaiting,loaded;
    int bg,key,ink,muted,selected,onSelected;
    int cols=4,rows=6,cw,ch,page,pages=1,epoch,pending=-1;
    int startTop;
    float density;

    int d(float v){return Math.round(v*density);}
    String tr(String a,String b){return ar?a:b;}
    int clamp(int n,int max){return Math.min(max,Math.max(1,n));}
    void tell(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    boolean rtl(){return getResources().getConfiguration().getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;}
    static final class Entry {
        final String id,name,pkg;
        final LauncherActivityInfo info;
        final ComponentName component;
        final UserHandle user;
        final String search;
        long usage;
        int priority;
        Entry(LauncherActivityInfo a,long serial){
            this(a,serial,a.getComponentName(),a.getUser(),labelOf(a));
        }
        static String labelOf(LauncherActivityInfo a){
            try{
                CharSequence label=a.getLabel();
                if(label!=null&&label.length()>0)return label.toString();
            }catch(RuntimeException unavailable){/* A broken label must not drop the activity. */}
            return a.getComponentName().getPackageName();
        }
        Entry(LauncherActivityInfo info,long serial,ComponentName component,UserHandle user,String label){
            this.info=info;this.component=component;this.user=user;
            pkg=component.getPackageName();
            name=label;search=normalize(name)+" "+pkg.toLowerCase(Locale.ROOT);
            id=serial+"|"+component.flattenToString();
        }
    }

    void palette(){
        String mode=prefs.getString("theme","black");
        tone=Arrays.asList(tones).indexOf(mode);
        if(tone<0)tone=(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES?0:1;
        int[] c=colors[tone];
        bg=c[0];key=c[1];ink=c[2];muted=c[3];selected=c[4];onSelected=c[5];
        light=tone==1;
        boolean wallpaper=prefs.getBoolean("wallpaper",true);
        Window window=getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if(wallpaper)window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        window.setNavigationBarColor(wallpaper?Color.TRANSPARENT:bg);
        window.setStatusBarColor(wallpaper?Color.TRANSPARENT:bg);
        int flags=0;
        if(!wallpaper&&light){
            flags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if(Build.VERSION.SDK_INT>=26)flags|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(flags);
        if(root!=null)root.setBackgroundColor(wallpaper?0x29000000:bg);
    }
    void refreshRate(){
        Display screen=getWindowManager().getDefaultDisplay();
        Display.Mode nativeMode=screen.getMode();
        float best=nativeMode.getRefreshRate();
        for(Display.Mode m:screen.getSupportedModes()){
            if(m.getPhysicalWidth()==nativeMode.getPhysicalWidth()&&m.getPhysicalHeight()==nativeMode.getPhysicalHeight())
                best=Math.max(best,m.getRefreshRate());
        }
        WindowManager.LayoutParams params=getWindow().getAttributes();
        params.preferredRefreshRate=best;
        getWindow().setAttributes(params);
    }
    GradientDrawable box(int color,int radius){
        GradientDrawable b=new GradientDrawable(); b.setColor(color); b.setCornerRadius(d(radius));return b;
    }
    LinearLayout line(boolean vertical){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(vertical?Gravity.CENTER_HORIZONTAL:Gravity.CENTER_VERTICAL);
        return l;
    }
    TextView label(String s,int size,int color){
        TextView t=new TextView(this); t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START); t.setIncludeFontPadding(true);
        return t;
    }
    ImageView icon(int res,int color){
        ImageView i=new ImageView(this); i.setImageResource(res);i.setColorFilter(color);return i;
    }
    void space(LinearLayout col,int size){col.addView(new Space(this),1,d(size));}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        density=getResources().getDisplayMetrics().density;
        ar=Locale.getDefault().getLanguage().equals("ar");
        prefs=getSharedPreferences("soul.home.v2",MODE_PRIVATE); pm=getPackageManager();
        launcher=getSystemService(LauncherApps.class);
        wm=AppWidgetManager.getInstance(this);host=new WidgetHost(this);
        pending=state==null?-1:state.getInt("pending",-1);
        page=state==null?0:state.getInt("page",0);
        firstSetup=state==null?!prefs.getBoolean("homePrompt",false):state.getBoolean("firstSetup");
        root=new FrameLayout(this);
        palette();refreshRate();
        desk=new FrameLayout(this);root.addView(desk,-1,-1);
        board=new Board();desk.addView(board,-1,-1);
        dots=line(false);dots.setGravity(Gravity.CENTER);
        desk.addView(dots,new FrameLayout.LayoutParams(-1,d(22),Gravity.BOTTOM));
        ghost=new ImageView(this);ghost.setVisibility(View.GONE);ghost.setAlpha(.93f);desk.addView(ghost);
        commands=line(false);commands.setGravity(Gravity.CENTER);commands.setVisibility(View.GONE);
        root.addView(commands,new FrameLayout.LayoutParams(-1,d(62),Gravity.BOTTOM));
        root.setOnApplyWindowInsetsListener((v,in)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets m=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(m.left,m.top,m.right,m.bottom);
            }
            return in;
        });
        board.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r<=l||b<=t||((r-l)==or-ol&&(b-t)==ob-ot&&cw>0))return;
            dimensions();
            render(false);
        });
        setContentView(root);
        restore();restoreLocalApps();
        sortRequested=prefs.getBoolean("sortWhenReady",false);
        if(items.isEmpty()){
            startup=label(tr("جارٍ تحميل التطبيقات…","Loading apps…"),16,Color.WHITE);
            startup.setGravity(Gravity.CENTER);
            startup.setPadding(d(20),d(12),d(20),d(12));
            startup.setBackground(box(0xc0212225,20));
            root.addView(startup,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        }
        IntentFilter changes=new IntentFilter();
        changes.addAction(Intent.ACTION_PACKAGE_ADDED); changes.addAction(Intent.ACTION_PACKAGE_REMOVED);
        changes.addAction(Intent.ACTION_PACKAGE_CHANGED); changes.addDataScheme("package");
        if(Build.VERSION.SDK_INT>=33)registerReceiver(packages,changes,Context.RECEIVER_EXPORTED);
        else registerReceiver(packages,changes);
        registered=true;
        board.setOnLongClickListener(v->{settings();return true;});
        board.setContentDescription(tr("الشاشة الرئيسية، ضغط مطول للإعدادات","Home, hold for settings"));
        if(firstSetup && state==null){
            prefs.edit().putBoolean("homePrompt",true).apply();
            root.post(()->{if(!isFinishing()&&pending<0)defaultHome(false);});
        }
    }
    void dimensions(){
        int w=board.getWidth(),h=board.getHeight();
        if(w<1||h<1)return;
        labels=prefs.getBoolean("labels",false);
        iconPercent=prefs.getInt("icon",84);
        dockEnabled=prefs.getBoolean("dock",false);
        cols=columns(prefs.getInt("cols",5));
        rows=Layout.rows(prefs.getInt("rows",7));
        side=Math.min(d(12),w/25);
        startTop=Math.min(d(12),h/40);
        bottomSpace=selecting?d(66):d(6);
        dockHeight=dockEnabled?Math.min(d(80),Math.min(w/5,h/6)):0;
        dockTop=h-bottomSpace-dockHeight;
        int available=Math.max(1,dockTop-startTop-d(24));
        if(w>h)rows=Math.min(rows,Math.max(2,available/d(50)));
        cw=Math.max(1,(w-2*side)/cols);ch=Math.max(1,available/rows);
        gridLeft=(w-cw*cols)/2;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)dots.getLayoutParams();
        lp.bottomMargin=bottomSpace+dockHeight;
        dots.setLayoutParams(lp);
    }
    void offerUsage(){
        firstSetup=false;
        if(!access()&&!prefs.contains("tilesEdited")&&!isFinishing()&&sheet==null&&pending<0)
            usageSheet();
    }
    void defaultHome(boolean manual){
        try{
            if(Build.VERSION.SDK_INT>=29){
                RoleManager m=getSystemService(RoleManager.class);
                if(m!=null && m.isRoleAvailable(RoleManager.ROLE_HOME)){
                    if(m.isRoleHeld(RoleManager.ROLE_HOME)){
                        if(!manual)offerUsage();else tell(tr("سول هو المشغّل الافتراضي","Soul is your default home"));
                        return;
                    }
                    startActivityForResult(m.createRequestRoleIntent(RoleManager.ROLE_HOME),DEFAULT);
                    return;
                }
            }
            startActivityForResult(new Intent(Settings.ACTION_HOME_SETTINGS),DEFAULT);
        }catch(RuntimeException e){firstSetup=false;openSettings(Settings.ACTION_HOME_SETTINGS);}
    }
    void openSettings(String action){
        try{startActivity(new Intent(action));}catch(RuntimeException e){tell(tr("الخيار غير متاح","Unavailable on this device"));}
    }
    @Override protected void onSaveInstanceState(Bundle out){
        out.putInt("pending",pending);out.putInt("page",page);
        out.putBoolean("firstSetup",firstSetup);super.onSaveInstanceState(out);
    }
    final LauncherApps.Callback changesCallback=new LauncherApps.Callback(){
        @Override public void onPackageRemoved(String pkg,UserHandle user){changed(pkg);}
        @Override public void onPackageAdded(String pkg,UserHandle user){changed(pkg);}
        @Override public void onPackageChanged(String pkg,UserHandle user){changed(pkg);}
        @Override public void onPackagesAvailable(String[] names,UserHandle user,boolean replacing){changed(names);}
        @Override public void onPackagesUnavailable(String[] names,UserHandle user,boolean replacing){
            if(!replacing)changed(names);
        }
    };
    boolean listening;
    @Override protected void onStart(){
        super.onStart();active=true;
        try{host.startListening();}catch(RuntimeException ignored){}
        if(!listening)try{launcher.registerCallback(changesCallback,handler);listening=true;}catch(RuntimeException ignored){}
        if(!loaded||dirty||!listening||sortRequested)reload(false);
    }
    @Override protected void onStop(){
        active=false;board.cancelDrag();handler.removeCallbacks(refresh);
        try{host.stopListening();}catch(RuntimeException ignored){}
        super.onStop();
    }
    @Override protected void onDestroy(){
        epoch++;close();artwork.close();worker.shutdownNow();handler.removeCallbacksAndMessages(null);
        if(registered)unregisterReceiver(packages);
        if(listening)launcher.unregisterCallback(changesCallback);
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);setIntent(i);
        close();board.cancelDrag();
        desk.animate().cancel();desk.setScaleX(1f);desk.setScaleY(1f);
        if(selecting)endSelection();
        // Reuse the live page, even if HOME interrupts a swipe or a sheet animation.
        if(!board.layers.isEmpty()){
            boolean moved=page!=0;
            page=0;board.prepare(0);board.settled();
            if(moved)updateDots();
        }else{
            page=0;render(false);
        }
        if(dirty&&!loading&&active)reload(false);
    }
    @Override public void onBackPressed(){
        if(board.dragging)board.cancelDrag();
        else if(selecting)endSelection();
        else if(page!=0){page=0;render(false);}
    }
    final Runnable refresh=()->{if(active&&!isDestroyed())reload(false);};
    void changed(String... names){
        Collections.addAll(changedPackages,names);
        dirty=true;
        handler.removeCallbacks(refresh);
        if(active)handler.postDelayed(refresh,280);
    }
    final BroadcastReceiver packages=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(i.getBooleanExtra(Intent.EXTRA_REPLACING,false) && Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction()))return;
            if(i.getData()!=null)changed(i.getData().getSchemeSpecificPart());
        }
    };
    boolean access(){
        AppOpsManager ops=getSystemService(AppOpsManager.class);
        try{return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())==AppOpsManager.MODE_ALLOWED;}
        catch(RuntimeException ex){return false;}
    }
    Map<String,UsageStats> stats(){
        if(!access())return Collections.emptyMap();
        try{
            long now=System.currentTimeMillis();
            Map<String,UsageStats> m=getSystemService(UsageStatsManager.class).queryAndAggregateUsageStats(now-28L*86400000L,now);
            if(m!=null)return m;
        }catch(RuntimeException ignored){}
        return Collections.emptyMap();
    }
    static final class Scan {
        final LinkedHashMap<String,Entry> found=new LinkedHashMap<>();
        final Set<String> removed=new HashSet<>();
        final Set<Long> paused=new HashSet<>();
    }
    void reload(boolean reorder){
        if(isDestroyed())return;
        if(reorder){
            sortRequested=true;
            prefs.edit().putBoolean("sortWhenReady",true).apply();
        }
        if(!active||selecting||board.busy()){refreshWaiting=true;dirty=true;return;}
        if(loading){dirty=true;return;}
        handler.removeCallbacks(refresh);
        loading=true;dirty=false;refreshWaiting=false;
        final boolean sortNow=sortRequested;
        final boolean rankApps=sortNow||items.isEmpty();
        final int token=++epoch;
        Set<String> known=new HashSet<>();
        for(Tile t:items)known.addAll(t.apps);
        Set<String> changed=new HashSet<>(changedPackages);
        changedPackages.clear();
        worker.execute(()->{
            Scan result=null;
            try{result=discover(known,rankApps);}
            catch(RuntimeException failed){android.util.Log.w("SoulHome","App discovery failed",failed);}
            finally{
                Scan completed=result;
                handler.post(()->finishScan(token,completed,changed,sortNow));
            }
        });
    }
    Scan discover(Set<String> known,boolean rankApps){
        Scan result=new Scan();
        UserManager users=getSystemService(UserManager.class);
        UserHandle me=android.os.Process.myUserHandle();
        List<UserHandle> profiles=users.getUserProfiles();
        if(!profiles.contains(me))return null;
        for(UserHandle user:profiles){
            if(Thread.currentThread().isInterrupted())return null;
            long serial=users.getSerialNumberForUser(user);
            if(serial<0){if(user.equals(me))return null;continue;}
            if(!user.equals(me)&&(!users.isUserUnlocked(user)||users.isQuietModeEnabled(user))){
                result.paused.add(serial);continue;
            }
            List<LauncherActivityInfo> found=launcher.getActivityList(null,user);
            if(found==null||found.isEmpty()){
                if(user.equals(me))return null;
                continue;
            }
            int start=result.found.size();
            for(LauncherActivityInfo activity:found){
                if(activity.getComponentName().getPackageName().equals(getPackageName()))continue;
                Entry e=new Entry(activity,serial);
                result.found.put(e.id,e);
            }
            if(result.found.size()==start){
                if(user.equals(me))return null;
                continue;
            }
            // Bulk results can be incomplete during updates, unlock or profile changes.
            // A second, package-specific lookup distinguishes those from removals.
            String prefix=serial+"|";
            Set<String> checked=new HashSet<>();
            for(String id:known){
                if(!id.startsWith(prefix)||result.found.containsKey(id))continue;
                ComponentName c=ComponentName.unflattenFromString(id.substring(prefix.length()));
                if(c==null){result.removed.add(id);continue;}
                String pkg=c.getPackageName();
                if(checked.add(pkg)){
                    List<LauncherActivityInfo> individual=launcher.getActivityList(pkg,user);
                    if(individual==null)return null;
                    for(LauncherActivityInfo a:individual){
                        Entry e=new Entry(a,serial);
                        result.found.put(e.id,e);
                    }
                }
                if(!result.found.containsKey(id)){
                    if(launcher.isActivityEnabled(c,user))return null;
                    result.removed.add(id);
                }
            }
        }
        if(rankApps)rankInitial(result,me);
        return result;
    }
    void rankInitial(Scan result,UserHandle me){
        String dial="",camera="";
        try{dial=getSystemService(android.telecom.TelecomManager.class).getDefaultDialerPackage();}catch(RuntimeException ignored){}
        try{
            ResolveInfo ri=pm.resolveActivity(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),PackageManager.MATCH_DEFAULT_ONLY);
            if(ri!=null)camera=ri.activityInfo.packageName;
        }catch(RuntimeException ignored){}
        Map<String,UsageStats> recent=stats();
        ArrayList<Entry> all=new ArrayList<>(result.found.values());
        for(Entry e:all){
            e.priority=rank(e.pkg,dial,camera);
            UsageStats u=recent.get(e.pkg);
            if(u!=null&&e.user.equals(me))e.usage=u.getTotalTimeInForeground();
        }
        Collator sort=Collator.getInstance();
        all.sort((a,b)->{
            int x=Integer.compare(a.priority,b.priority);
            if(x!=0)return x;
            x=Long.compare(b.usage,a.usage);
            return x!=0?x:sort.compare(a.name,b.name);
        });
        result.found.clear();
        for(int i=0;i<4;i++)for(Entry e:all)if(e.priority==i){result.found.put(e.id,e);break;}
        for(Entry e:all)result.found.put(e.id,e);
    }
    void finishScan(int token,Scan result,Set<String> changed,boolean sortNow){
        if(isDestroyed()||token!=epoch)return;
        loading=false;
        if(!active||board.busy()||selecting){
            changedPackages.addAll(changed);refreshWaiting=true;dirty=true;return;
        }
        if(result==null||result.found.isEmpty()){
            changedPackages.addAll(changed);dirty=true;
            if(startup!=null){
                startup.setText(tr("تعذّر تحميل التطبيقات. اضغط للمحاولة مجدداً","Couldn’t load apps. Tap to retry."));
                startup.setOnClickListener(v->{failures=0;reload(false);});
            }
            handler.removeCallbacks(refresh);
            if(failures<3)handler.postDelayed(refresh,500L<<failures++);
            return;
        }
        failures=0;
        if(startup!=null){root.removeView(startup);startup=null;}
        boolean redraw=!loaded;
        for(Entry e:apps.values()){
            if(result.found.containsKey(e.id)||result.removed.contains(e.id))continue;
            boolean paused=false;
            for(long serial:result.paused)if(e.id.startsWith(serial+"|")){paused=true;break;}
            if(!paused)result.found.put(e.id,e);
        }
        for(Entry e:result.found.values()){
            Entry old=apps.get(e.id);
            if(old==null||!old.name.equals(e.name))redraw=true;
            if(changed.contains(e.pkg)){artwork.invalidate(e.id);redraw=true;}
        }
        if(!apps.keySet().equals(result.found.keySet()))redraw=true;
        for(String id:result.removed)artwork.remove(id);
        apps.clear();apps.putAll(result.found);
        boolean layoutChanged=reconcile(items,apps.keySet(),result.removed,sortNow);
        if(sortNow){
            page=0;sortRequested=false;
            prefs.edit().remove("sortWhenReady").apply();
        }
        if(prefs.getBoolean("dock",false)&&!prefs.getBoolean("seeded",false)&&!items.isEmpty()){
            seedDock(items);layoutChanged=true;
            prefs.edit().putBoolean("seeded",true).apply();
        }
        loaded=true;
        if(layoutChanged)save();
        if(redraw||layoutChanged){saveLocalNames();render(false);}
        if(refreshResults!=null)refreshResults.run();
        if(dirty||sortRequested){handler.removeCallbacks(refresh);handler.post(refresh);}
    }
    void save(){
        org.json.JSONArray data=new org.json.JSONArray();
        for(Tile t:items)data.put(new org.json.JSONArray().put(t.w).put(t.h).put(t.widget).put(new org.json.JSONArray(t.apps)).put(t.pinned));
        prefs.edit().putString("tiles",data.toString()).apply();
    }
    void restore(){
        try{
            org.json.JSONArray data=new org.json.JSONArray(prefs.getString("tiles","[]"));
            for(int i=0;i<data.length();i++){
                org.json.JSONArray row=data.optJSONArray(i);if(row==null)continue;
                Tile t=new Tile();t.w=clamp(row.optInt(0,1),10);t.h=clamp(row.optInt(1,1),10);
                t.widget=row.optInt(2,-1);t.pinned=!t.widget()&&row.optBoolean(4,false);
                org.json.JSONArray ids=row.optJSONArray(3);
                if(ids!=null)for(int k=0;k<ids.length();k++)t.apps.add(ids.getString(k));
                if(t.widget()||!t.apps.isEmpty())items.add(t);
            }
        }catch(org.json.JSONException ignored){}
    }

    // Reconstruct launchable personal tiles directly from the saved layout.
    // Other profiles stay paused until Android confirms they are accessible.
    void restoreLocalApps(){
        if(items.isEmpty())return;
        UserHandle me=android.os.Process.myUserHandle();
        try{
            long serial=getSystemService(UserManager.class).getSerialNumberForUser(me);
            String prefix=serial+"|";
            org.json.JSONObject names=new org.json.JSONObject(prefs.getString("localNames","{}"));
            for(Tile tile:items)for(String id:tile.apps){
                if(!id.startsWith(prefix))continue;
                ComponentName component=ComponentName.unflattenFromString(id.substring(prefix.length()));
                if(component!=null)apps.put(id,new Entry(null,serial,component,me,
                        names.optString(id,component.getPackageName())));
            }
        }catch(org.json.JSONException|RuntimeException unavailable){
            android.util.Log.w("SoulHome","Cannot restore saved app labels",unavailable);
        }
    }
    void saveLocalNames(){
        org.json.JSONObject names=new org.json.JSONObject();
        try{
            for(Entry e:apps.values())if(e.user.equals(android.os.Process.myUserHandle()))names.put(e.id,e.name);
            prefs.edit().putString("localNames",names.toString()).apply();
        }catch(org.json.JSONException ignored){}
    }
    void edited(){prefs.edit().putBoolean("tilesEdited",true).apply();save();}
    void launch(String id){
        Entry e=apps.get(id);
        if(e==null){tell(tr("التطبيق غير متاح","App unavailable"));return;}
        try{
            if(e.user.equals(android.os.Process.myUserHandle())){
                Intent main=Intent.makeMainActivity(e.component);
                main.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(main);
            }else launcher.startMainActivity(e.component,e.user,null,null);
            close();
        }catch(RuntimeException ex){
            try{launcher.startMainActivity(e.component,e.user,null,null);close();}
            catch(RuntimeException ignored){tell(tr("تعذّر فتح التطبيق","Could not open app"));changed();}
        }
    }
    int dockCell(){return Math.min((board.getWidth()-2*side)/MAX_PINS,d(88));}
    int width(Tile t){return t.page==DOCK?dockCell():Math.min(t.w,cols)*cw;}
    int height(Tile t){return t.page==DOCK?dockHeight:Math.min(t.h,rows)*ch;}
    int left(Tile t){
        int pos=t.page==DOCK?(board.getWidth()-dockCell()*dockItems.size())/2+t.x*dockCell():gridLeft+t.x*cw;
        return rtl()?board.getWidth()-pos-width(t):pos;
    }
    int top(Tile t){return t.page==DOCK?dockTop:startTop+t.y*ch;}
    boolean here(Tile t){return t.page==page||t.page==DOCK;}
    ImageView appIcon(String id,boolean large){
        ImageView im=new ImageView(this);
        im.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artwork.load(im,apps.get(id),large);
        return im;
    }
    View appView(Tile t,int w,int h){
        boolean dock=t.page==DOCK;
        boolean named=labels&&!dock&&!t.group()&&h>d(54);
        int room=h-(named?d(20):0);
        int size=Math.max(1,Math.min(w,room)*(dock?76:iconPercent)/100);
        LinearLayout content=line(true);content.setGravity(Gravity.CENTER);
        if(t.group()){
            GridLayout preview=new GridLayout(this);preview.setColumnCount(2);
            int pad=Math.max(1,size/12),edge=Math.max(1,(size-2*pad)/2);
            preview.setPadding(pad,pad,pad,pad);
            preview.setBackground(box(alpha(key,226),Math.max(10,(int)(size/density*.30f))));
            for(int i=0;i<Math.min(4,t.apps.size());i++){
                ImageView im=appIcon(t.apps.get(i),size>d(125));
                im.setPadding(d(1),d(1),d(1),d(1));preview.addView(im,edge,edge);
            }
            content.addView(preview,size,size);
            content.setContentDescription(tr("مجموعة، ","Folder, ")+t.apps.size());
        }else{
            String id=t.apps.get(0);
            Entry e=apps.get(id);
            ImageView im=appIcon(id,size>d(52)||t.w>1||t.h>1);
            if(!dock&&t.w!=t.h){
                FrameLayout tray=new FrameLayout(this);
                tray.setBackground(box(alpha(key,200),20));
                int iw=Math.max(1,w-d(6)),ih=Math.max(1,room-d(6));
                size=Math.min(size,Math.min(iw,ih));
                tray.addView(im,new FrameLayout.LayoutParams(size,size,Gravity.CENTER));
                content.addView(tray,iw,ih);
            }else content.addView(im,size,size);
            String title=e==null?tr("متوقف","Paused"):e.name;
            content.setContentDescription(title);
            if(named){
                boolean photo=prefs.getBoolean("wallpaper",true);
                TextView name=label(title,12,photo?Color.WHITE:ink);
                if(photo)name.setShadowLayer(d(3),0,d(1),0xdf000000);
                name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);name.setGravity(Gravity.CENTER);
                name.setPadding(d(2),0,d(2),0);content.addView(name,-1,d(20));
            }
        }
        content.setOnClickListener(v->{if(selecting)select(t);else if(t.group())folder(t);else launch(t.apps.get(0));});
        content.setOnLongClickListener(v->{if(!selecting)options(t);return true;});
        return content;
    }
    static int alpha(int c,int a){return (c&0xffffff)|(a<<24);}
    FrameLayout.LayoutParams at(int width,int height,int x,int y){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(width,height,Gravity.TOP|Gravity.LEFT);
        p.leftMargin=x;p.topMargin=y;return p;
    }
    void render(boolean animate){
        if(cw<=0||items.isEmpty())return;
        pages=arrange(items,cols,rows,dockEnabled);
        page=Math.max(0,Math.min(page,pages-1));
        dockItems.clear();
        for(Tile t:items)if(t.page==DOCK)dockItems.add(t);
        board.populate(animate);
        updateDots();
    }
    void updateDots(){
        dots.removeAllViews();
        dots.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        int mark=prefs.getBoolean("mirror",false)?pages-1-page:page;
        boolean photo=prefs.getBoolean("wallpaper",true);
        if(pages>1){
            LinearLayout pill=line(false);
            pill.setPadding(d(6),0,d(6),0);
            if(photo)pill.setBackground(box(0x55000000,10));
            for(int n=0;n<pages;n++){
                if(pages>11&&Math.abs(n-mark)>3&&n!=0&&n!=pages-1)continue;
                View dot=new View(this);dot.setBackground(box(photo?Color.WHITE:ink,4));
                dot.setAlpha(n==mark?1f:.48f);
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(d(n==mark?15:5),d(5));
                p.setMargins(d(3),0,d(3),0);pill.addView(dot,p);
            }
            dots.addView(pill,-2,d(17));
        }
        dots.setContentDescription((page+1)+" / "+pages);
    }
    void performSwipe(float dx,float dy,float x){
        int action=swipe(dx<0,Math.abs(dx)>Math.abs(dy),dy<0,prefs.getBoolean("mirror",false),
                page,pages,x>board.getWidth()/2f,prefs.getInt("down",0),sheet!=null);
        if(action==NEXT||action==BACK){board.settle(action==NEXT?1:-1);return;}
        board.settle(0);
        if(selecting)return;
        switch(action){
            case UP:case LEFT:case RIGHT:
                String target=prefs.getString("direction"+action,"");
                if(!target.isEmpty())launch(target);
                else if(action==UP)pick(action);
                break;
            case SEARCH:search();break;
            case QUICK:case ALERTS:
                if(!Panels.show(action==QUICK)){
                    if(!Panels.connected())panelSettings();
                    else tell(tr("تعذّر فتح لوحة النظام","System panel unavailable"));
                }
                break;
        }
    }

    /** Adjacent pages are prepared between gestures. A swipe only translates three layers. */
    final class Board extends FrameLayout {
        final HashMap<Integer,FrameLayout> layers=new HashMap<>();
        final HashMap<Tile,View> tiles=new HashMap<>();
        final HashMap<Tile,Boolean> priorPins=new HashMap<>();
        final Runnable warm=()->{
            if(busy()||!active||items.isEmpty())return;
            prepare(page+1);prepare(page-1);
        };
        float x0,y0,offset;
        int transition;
        boolean stopped=true,dragging,sizing,swiping,moved,longHeld,scrollWidget,horizontal,settling;
        Tile held,hover,combine;
        int fromPage,fromW,fromH,edge;
        boolean after,center;
        final ArrayList<Tile> before=new ArrayList<>();
        final int slop=ViewConfiguration.get(Home.this).getScaledTouchSlop();
        Board(){super(Home.this);setClickable(true);setMotionEventSplittingEnabled(false);}
        boolean busy(){return dragging||swiping||!stopped||settling;}
        int direction(){return prefs.getBoolean("mirror",false)?-1:1;}
        void scheduleWarm(){removeCallbacks(warm);postOnAnimationDelayed(warm,80);}
        void resetLayers(){
            removeCallbacks(warm);transition++;settling=false;offset=0;
            for(FrameLayout layer:layers.values())layer.animate().setListener(null).withEndAction(null).cancel();
            removeAllViews();layers.clear();tiles.clear();views.clear();
        }
        void populate(boolean animate){
            HashMap<Tile,PointF> origins=new HashMap<>();
            if(animate)for(Map.Entry<Tile,View> e:views.entrySet()){
                View v=e.getValue();
                if(v.getWidth()>0)origins.put(e.getKey(),new PointF(v.getX(),v.getY()));
            }
            resetLayers();prepare(page);
            if(dockEnabled){
                View rail=new View(Home.this);
                int rw=Math.min(getWidth()-2*side,dockCell()*MAX_PINS+d(8));
                rail.setBackground(box(alpha(key,202),26));
                addView(rail,at(rw,dockHeight,(getWidth()-rw)/2,dockTop));
                for(Tile t:dockItems)attachTile(this,t);
            }
            refreshCurrent();
            for(Map.Entry<Tile,PointF> e:origins.entrySet()){
                View v=views.get(e.getKey());if(v==null)continue;
                Tile t=e.getKey();
                v.setTranslationX(e.getValue().x-left(t));v.setTranslationY(e.getValue().y-top(t));
                v.animate().translationX(0).translationY(0).setDuration(170).start();
            }
            if(!dragging)scheduleWarm();
        }
        void attachTile(FrameLayout parent,Tile t){
            int w=width(t),h=height(t);
            View v=t.widget()?widgetView(t,w,h):appView(t,w,h);
            if(selecting){
                FrameLayout wrap=new FrameLayout(Home.this);
                wrap.addView(v,-1,-1);
                View cover=new View(Home.this);cover.setOnClickListener(x->select(t));
                cover.setContentDescription(v.getContentDescription());
                wrap.addView(cover,-1,-1);
                if(chosen.contains(t)){
                    GradientDrawable border=box(alpha(selected,65),18);border.setStroke(d(2),selected);
                    cover.setBackground(border);
                    ImageView check=icon(R.drawable.ic_check,onSelected);
                    check.setBackground(box(selected,13));check.setPadding(d(3),d(3),d(3),d(3));
                    wrap.addView(check,new LayoutParams(d(23),d(23),Gravity.TOP|Gravity.END));
                }
                v=wrap;
            }
            tiles.put(t,v);
            if(dragging&&held==t&&!sizing)v.setVisibility(INVISIBLE);
            parent.addView(v,at(w,h,left(t),top(t)));
        }
        void prepare(int index){
            if(index<0||index>=pages||layers.containsKey(index))return;
            FrameLayout layer=new FrameLayout(Home.this);
            layers.put(index,layer);
            for(Tile t:items)if(t.page==index)attachTile(layer,t);
            layer.setTranslationX((index-page)*direction()*getWidth());
            layer.setImportantForAccessibility(index==page?IMPORTANT_FOR_ACCESSIBILITY_AUTO:IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            addView(layer,0,new LayoutParams(-1,-1));
        }
        void refreshCurrent(){
            views.clear();
            for(Map.Entry<Tile,View> e:tiles.entrySet())if(here(e.getKey()))views.put(e.getKey(),e.getValue());
        }
        void follow(float dx){
            int dir=direction();
            int next=page+(dx<0?dir:-dir);
            prepare(next);
            offset=(next<0||next>=pages)?dx*.12f:dx;
            int w=getWidth();
            for(int n=page-1;n<=page+1;n++){
                FrameLayout f=layers.get(n);if(f!=null)f.setTranslationX((n-page)*dir*w+offset);
            }
        }
        void settled(){
            transition++;settling=false;offset=0;
            Iterator<Map.Entry<Integer,FrameLayout>> it=layers.entrySet().iterator();
            while(it.hasNext()){
                Map.Entry<Integer,FrameLayout> e=it.next();
                int n=e.getKey();FrameLayout f=e.getValue();
                f.animate().withEndAction(null).cancel();
                if(Math.abs(n-page)>1){removeView(f);it.remove();continue;}
                f.setTranslationX((n-page)*direction()*getWidth());
                f.setImportantForAccessibility(n==page?IMPORTANT_FOR_ACCESSIBILITY_AUTO:IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
            tiles.entrySet().removeIf(e->e.getKey().page!=DOCK&&!layers.containsKey(e.getKey().page));
            refreshCurrent();scheduleWarm();flush();
        }
        void settle(int change){
            if(layers.isEmpty()||(change==0&&offset==0))return;
            prepare(page+change);page+=change;settling=true;
            final int token=++transition;
            if(change!=0)updateDots();
            for(Map.Entry<Integer,FrameLayout> e:layers.entrySet()){
                ViewPropertyAnimator animation=e.getValue().animate()
                        .translationX((e.getKey()-page)*direction()*getWidth())
                        .setDuration(change==0?145:205).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
                if(e.getKey()==page)animation.withEndAction(()->{if(token==transition)settled();});
                animation.start();
            }
        }
        void flush(){
            if(refreshWaiting&&!busy()&&!selecting&&active){
                refreshWaiting=false;handler.removeCallbacks(refresh);handler.post(refresh);
            }
        }
        Tile hit(float x,float y){
            for(Tile t:items)if(here(t)&&x>=left(t)&&x<left(t)+width(t)&&y>=top(t)&&y<top(t)+height(t))return t;
            return null;
        }
        void stopChildren(MotionEvent ev){
            MotionEvent stop=MotionEvent.obtain(ev);stop.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(stop);stop.recycle();
        }
        final Runnable hold=()->{
            if(stopped||swiping||sheet!=null||!active||scrollWidget)return;
            longHeld=true;
            MotionEvent cancel=MotionEvent.obtain(SystemClock.uptimeMillis(),SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,x0,y0,0);
            super.dispatchTouchEvent(cancel);cancel.recycle();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if(selecting){if(held!=null)select(held);return;}
            if(held==null){settings();return;}
            View child=views.get(held);
            if(child==null||child.getWidth()<1||child.getHeight()<1)return;
            fromPage=page;fromW=held.w;fromH=held.h;
            before.clear();before.addAll(items);priorPins.clear();
            for(Tile t:items)priorPins.put(t,t.pinned);
            dragging=true;
            if(!sizing){
                int w=child.getWidth(),h=child.getHeight();
                // A drag snapshot has a bounded pixel count even for full-screen widgets.
                float scale=Math.min(1f,900f/Math.max(w,h));
                Bitmap snapshot=Bitmap.createBitmap(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)),Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(snapshot);canvas.scale(scale,scale);
                try{child.draw(canvas);}catch(RuntimeException ex){canvas.drawColor(key);}
                ghost.setImageBitmap(snapshot);ghost.setScaleType(ImageView.ScaleType.FIT_XY);
                ghost.setLayoutParams(at(w,h,0,0));ghost.setVisibility(VISIBLE);position(x0,y0);
                child.setVisibility(INVISIBLE);
            }
        };
        void position(float x,float y){
            ghost.setTranslationX(x-ghost.getLayoutParams().width/2f);
            ghost.setTranslationY(y-ghost.getLayoutParams().height/2f-d(10));
        }
        final Runnable over=()->{
            if(!dragging||sizing||hover==null||hover==held)return;
            if(center&&!held.widget()&&!held.group()&&!hover.widget()){
                combine=hover;View v=views.get(hover);
                if(v!=null){v.animate().scaleX(.82f).scaleY(.82f).setDuration(130).start();performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
                return;
            }
            if(hover.page==DOCK&&held.widget())return;
            if(dockEnabled&&held.pinned!=hover.pinned){
                if(hover.pinned&&dockItems.size()>=MAX_PINS)hover.pinned=false;
                held.pinned=!held.pinned;
            }
            if(move(items,held,hover,after,false))render(true);
        };
        final Runnable flip=new Runnable(){
            @Override public void run(){
                if(!dragging||sizing||edge==0)return;
                int next=page+edge;
                if(next<0||next>=pages)return;
                clearHover();page=next;render(false);
                handler.postDelayed(this,750);
            }
        };
        void clearHover(){
            handler.removeCallbacks(over);
            View v=views.get(combine);
            if(v!=null)v.animate().scaleX(1).scaleY(1).setDuration(120).start();
            hover=combine=null;
        }
        void drag(float x,float y){
            if(!moved&&Math.hypot(x-x0,y-y0)<slop)return;
            moved=true;
            if(sizing){
                int w=fromW+Math.round((rtl()?-1:1)*(x-x0)/cw);
                int h=fromH+Math.round((y0-y)/ch);
                resize(held,w,h);return;
            }
            position(x,y);
            int dir=(x<d(16)?-1:x>getWidth()-d(16)?1:0)*direction();
            if(edge!=dir){edge=dir;handler.removeCallbacks(flip);if(edge!=0)handler.postDelayed(flip,540);}
            if(edge!=0){clearHover();return;}
            Tile t=hit(x,y);
            if(t==null||t==held){clearHover();return;}
            float rx=(x-left(t))/width(t),ry=(y-top(t))/height(t);
            boolean merge=rx>.24f&&rx<.76f&&ry>.2f&&ry<.8f&&!held.widget()&&!held.group()&&!t.widget();
            boolean end=rtl()?rx<.5f:rx>.5f;
            if(hover!=t||center!=merge||(!merge&&end!=after)){
                clearHover();hover=t;after=end;center=merge;handler.postDelayed(over,merge?440:210);
            }
        }
        void cancelDrag(){
            if(settling||offset!=0)settled();
            finish(false);
        }
        void finish(boolean commit){
            handler.removeCallbacks(hold);handler.removeCallbacks(flip);edge=0;
            if(dragging){
                Tile focus=held;
                if(commit&&moved){
                    if(combine!=null){move(items,held,combine,false,true);focus=combine;}
                    else if(!sizing&&dockEnabled&&!held.widget()&&lastY>=dockTop&&dockItems.size()<MAX_PINS)held.pinned=true;
                    else if(!sizing&&held.page!=page&&lastY<dockTop){
                        Tile last=null;
                        for(Tile a:items)if(a.page==page&&a!=held)last=a;
                        held.pinned=false;
                        if(last!=null)move(items,held,last,true,false);
                    }
                }else{
                    items.clear();items.addAll(before);
                    for(Tile t:items)t.pinned=Boolean.TRUE.equals(priorPins.get(t));
                    held.w=fromW;held.h=fromH;page=fromPage;
                }
                clearHover();dragging=false;
                ghost.setVisibility(GONE);ghost.setImageDrawable(null);
                if(commit&&moved){
                    arrange(items,cols,rows,dockEnabled);
                    if(focus.page!=DOCK)page=focus.page;
                    edited();
                }
                render(false);
                if(commit&&!moved)options(held);
                before.clear();priorPins.clear();
            }
            stopped=true;swiping=false;held=null;longHeld=false;sizing=false;scrollWidget=false;
            flush();
        }
        float lastY;
        @Override public boolean dispatchTouchEvent(MotionEvent ev){
            float x=ev.getX(),y=ev.getY();lastY=y;
            int act=ev.getActionMasked();
            if(act==MotionEvent.ACTION_DOWN){
                if(settling)settled();
                x0=x;y0=y;moved=stopped=swiping=longHeld=scrollWidget=false;
                held=hit(x,y);
                sizing=held!=null&&held.page!=DOCK&&(rtl()?x-left(held)<d(21):left(held)+width(held)-x<d(21))&&y-top(held)<d(22);
                handler.postDelayed(hold,Math.max(340,ViewConfiguration.getLongPressTimeout()-65));
            }else if(act==MotionEvent.ACTION_CANCEL||act==MotionEvent.ACTION_POINTER_DOWN){
                stopChildren(ev);cancelDrag();return true;
            }
            if(stopped)return true;
            if(act==MotionEvent.ACTION_MOVE){
                if(dragging){drag(x,y);return true;}
                if(longHeld)return true;
                float dx=x-x0,dy=y-y0;
                if(!swiping&&!scrollWidget&&Math.hypot(dx,dy)>slop){
                    handler.removeCallbacks(hold);
                    horizontal=Math.abs(dx)>Math.abs(dy);
                    if(!selecting&&held!=null&&held.widget()&&!horizontal)scrollWidget=true;
                    else{stopChildren(ev);swiping=true;}
                }
                if(swiping){if(horizontal)follow(dx);return true;}
            }
            if(act==MotionEvent.ACTION_UP){
                handler.removeCallbacks(hold);
                if(dragging||longHeld){finish(true);return true;}
                if(swiping){
                    float dx=x-x0,dy=y-y0;
                    if(Math.abs(horizontal?dx:dy)>Math.max(slop*2,d(42)))performSwipe(horizontal?dx:0,horizontal?0:dy,x0);
                    else settle(0);
                    finish(true);return true;
                }
                boolean result=super.dispatchTouchEvent(ev);
                finish(true);return result;
            }
            return super.dispatchTouchEvent(ev);
        }
    }

    void close(){if(sheet!=null){Dialog old=sheet;sheet=null;refreshResults=null;old.dismiss();}}
    void previewScale(float scale){
        desk.setPivotX(desk.getWidth()*.5f);
        desk.setPivotY(0);
        desk.animate().cancel();
        if(desk.getScaleX()==scale&&desk.getScaleY()==scale)return;
        desk.animate().scaleX(scale).scaleY(scale).setDuration(235)
            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
    }
    LinearLayout sheet(String title){return sheet(title,.67f,this::settings);}
    LinearLayout sheet(String title,float fraction,Runnable back){
        close();
        Dialog dlg=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        sheet=dlg;refreshResults=null;
        LinearLayout pane=line(true);pane.setBackground(box(bg,30));
        int nav=Build.VERSION.SDK_INT>=35?root.getPaddingBottom():0;
        pane.setPadding(d(16),d(10),d(16),d(12)+nav);
        View grip=new View(this);grip.setBackground(box(alpha(muted,126),3));pane.addView(grip,d(34),d(4));
        space(pane,7);
        if(!title.isEmpty()){
            LinearLayout header=line(false);
            if(back!=null){
                ImageView prev=icon(rtl()?R.drawable.ic_arrow_right:R.drawable.ic_arrow_left,ink);
                prev.setPadding(d(11),d(11),d(11),d(11));prev.setContentDescription(tr("رجوع","Back"));
                prev.setOnClickListener(v->back.run());header.addView(prev,d(44),d(44));
            }
            TextView heading=label(title,20,ink);heading.setTypeface(Typeface.DEFAULT_BOLD);
            heading.setSingleLine();heading.setEllipsize(TextUtils.TruncateAt.END);
            heading.setPadding(d(5),0,d(4),0);
            header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
            TextView done=button(tr("تم","Done"),this::close,true);
            header.addView(done,d(66),d(40));pane.addView(header,-1,d(48));space(pane,9);
        }
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout body=line(true);scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        pane.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        dlg.setContentView(pane);
        Window win=dlg.getWindow();
        win.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        win.setDimAmount(.28f);
        dlg.setCanceledOnTouchOutside(true);
        if(back!=null)dlg.setOnCancelListener(d->{
            if(sheet==dlg&&active&&!isFinishing())back.run();
        });
        dlg.setOnDismissListener(d->{
            if(sheet==dlg){sheet=null;refreshResults=null;}
            if(sheet==null&&!isDestroyed())previewScale(1f);
        });
        dlg.show();
        int height=desk.getHeight()>0?desk.getHeight():getResources().getDisplayMetrics().heightPixels;
        int width=root.getWidth()>0?root.getWidth():getResources().getDisplayMetrics().widthPixels;
        float used=Math.min(.88f,Math.max(fraction,Math.min(1f,(float)d(300)/height)));
        win.setLayout(Math.min(d(520),width),Math.round(height*used)+nav);
        previewScale(Math.max(.12f,1f-used-.025f));
        return body;
    }
    TextView button(String title,Runnable action,boolean primary){
        TextView t=label(title,14,primary?onSelected:ink);
        t.setBackground(box(primary?selected:key,16));t.setGravity(Gravity.CENTER);
        t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setOnClickListener(v->action.run());return t;
    }
    void equal(LinearLayout line,View v,int h){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(h),1);
        lp.setMargins(d(3),0,d(3),0);line.addView(v,lp);
    }
    void buttonRow(LinearLayout body,String[] titles,int chosenIndex,java.util.function.IntConsumer select){
        LinearLayout choices=line(false);
        for(int i=0;i<titles.length;i++){
            int index=i;
            TextView b=button(titles[i],()->select.accept(index),i==chosenIndex);
            b.setSelected(i==chosenIndex);equal(choices,b,46);
        }
        body.addView(choices,-1,-2);space(body,9);
    }
    LinearLayout row(LinearLayout l,int res,String title,String sub,Runnable onClick){
        LinearLayout r=line(false);r.setPadding(d(14),d(10),d(14),d(10));
        r.setMinimumHeight(d(58));r.setBackground(box(key,18));
        if(res!=0)r.addView(icon(res,ink),d(22),d(22));
        LinearLayout texts=line(true);texts.setPadding(d(12),0,d(10),0);
        texts.addView(label(title,16,ink),-1,-2);
        if(sub!=null){space(texts,1);texts.addView(label(sub,13,muted),-1,-2);}
        r.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
        if(onClick!=null){
            r.addView(icon(rtl()?R.drawable.ic_arrow_left:R.drawable.ic_arrow_right,muted),d(16),d(16));
            r.setOnClickListener(v->onClick.run());
            r.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(alpha(selected,54)),null,box(Color.WHITE,18)));
        }
        l.addView(r,-1,-2);space(l,6);return r;
    }
    void section(LinearLayout l,String title){
        space(l,9);TextView t=label(title,14,muted);
        t.setPadding(d(5),0,d(5),d(9));l.addView(t,-1,-2);
    }
    void toggle(LinearLayout l,int res,String title,String id,boolean fallback,Runnable onChange){
        LinearLayout r=row(l,res,title,null,null);
        Switch tick=new Switch(this);tick.setChecked(prefs.getBoolean(id,fallback));
        tick.setContentDescription(title);
        tick.setThumbTintList(android.content.res.ColorStateList.valueOf(ink));
        tick.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{alpha(selected,190),alpha(muted,60)}));
        tick.setOnCheckedChangeListener((v,value)->{
            prefs.edit().putBoolean(id,value).apply();onChange.run();
        });
        r.setOnClickListener(v->tick.toggle());r.addView(tick,-2,d(40));
    }
    String direction(int code){return code==UP?tr("سحب للأعلى","Swipe up"):code==LEFT?tr("سحب لليسار","Swipe left"):tr("سحب لليمين","Swipe right");}
    String downLabel(int mode){
        switch(mode){
            case DOWN_NOTIFICATIONS:return tr("الإشعارات","Notifications");
            case DOWN_TOOLS:return tr("الأدوات السريعة","Quick settings");
            case SPLIT_QUICK_RIGHT:return tr("يمين للأدوات، يسار للإشعارات","Right for quick settings, left for notifications");
            case SPLIT_QUICK_LEFT:return tr("يمين للإشعارات، يسار للأدوات","Right for notifications, left for quick settings");
            default:return tr("بحث عام","Universal search");
        }
    }
    void refreshGrid(){dimensions();render(false);}
    void settings(){
        if(selecting){selectionMenu();return;}
        LinearLayout l=sheet(tr("إعدادات سول","Soul settings"),.57f,null);
        LinearLayout quick=line(false);
        quickAction(quick,R.drawable.ic_shapes,tr("ودجات","Widgets"),this::widgets);
        quickAction(quick,R.drawable.ic_check,tr("تحديد","Select"),()->startSelection(null));
        quickAction(quick,R.drawable.ic_palette,tr("المظهر","Appearance"),this::appearance);
        l.addView(quick,-1,-2);space(l,13);
        row(l,R.drawable.ic_menu,tr("الشبكة والأيقونات","Grid & icons"),dimensionsText(),this::gridMenu);
        row(l,R.drawable.ic_hand,tr("إيماءات السحب","Gestures"),null,this::gestures);
        row(l,R.drawable.ic_clock,tr("ترتيب التطبيقات","Arrange apps"),null,this::sorting);
        row(l,R.drawable.ic_home_line,tr("المشغّل الافتراضي","Default home"),null,()->{close();defaultHome(true);});
    }
    void quickAction(LinearLayout l,int res,String text,Runnable action){
        LinearLayout v=line(true);v.setGravity(Gravity.CENTER);
        v.setBackground(box(key,20));v.addView(icon(res,ink),d(24),d(24));space(v,6);
        TextView label=label(text,13,ink);label.setGravity(Gravity.CENTER);v.addView(label,-1,-2);
        v.setOnClickListener(x->action.run());equal(l,v,78);
    }
    String dimensionsText(){return prefs.getInt("cols",5)+" × "+prefs.getInt("rows",7)+"    ·    "+prefs.getInt("icon",84)+"%";}
    void gridMenu(){
        LinearLayout l=sheet(tr("الشبكة والأيقونات","Grid & icons"),.63f,this::settings);
        stepper(l,tr("الأعمدة","Columns"),"cols",5,3,6,1);
        stepper(l,tr("الصفوف","Rows"),"rows",7,4,10,1);
        stepper(l,tr("حجم الأيقونات","Icon size"),"icon",84,60,100,4);
        space(l,6);
        toggle(l,R.drawable.ic_menu,tr("أسماء التطبيقات","App labels"),"labels",false,this::refreshGrid);
        toggle(l,R.drawable.ic_home_line,tr("الدوك السفلي","Bottom dock"),"dock",false,()->{
            if(prefs.getBoolean("dock",false)&&!prefs.getBoolean("seeded",false)&&!items.isEmpty()){
                seedDock(items);prefs.edit().putBoolean("seeded",true).apply();
            }
            refreshGrid();save();
        });
        section(l,tr("اضغط مطوّلاً على أيقونة لتثبيتها أو تغيير مساحتها.","Hold an icon to pin it or change its footprint."));
    }
    void stepper(LinearLayout body,String name,String id,int initial,int min,int max,int step){
        LinearLayout r=line(false);r.setBackground(box(key,18));r.setPadding(d(15),d(5),d(8),d(5));
        r.addView(label(name,15,ink),new LinearLayout.LayoutParams(0,-2,1));
        TextView value=label("",16,ink);value.setGravity(Gravity.CENTER);
        Runnable update=()->value.setText(String.valueOf(prefs.getInt(id,initial))+(id.equals("icon")?"%":""));
        update.run();
        for(int delta:new int[]{-step,step}){
            TextView b=button(delta<0?"−":"+",()->{
                int n=Math.max(min,Math.min(max,prefs.getInt(id,initial)+delta));
                prefs.edit().putInt(id,n).apply();update.run();refreshGrid();
            },false);
            b.setTextSize(22);b.setBackground(box(alpha(ink,20),14));
            b.setContentDescription(name+(delta<0?" −":" +"));
            r.addView(b,d(44),d(44));if(delta<0)r.addView(value,d(58),d(44));
        }
        body.addView(r,-1,-2);space(body,6);
    }
    void appearance(){
        LinearLayout l=sheet(tr("المظهر","Appearance"),.64f,this::settings);
        toggle(l,R.drawable.ic_home_line,tr("خلفية الهاتف","Phone wallpaper"),"wallpaper",true,()->{palette();render(false);});
        row(l,R.drawable.ic_palette,tr("تغيير الخلفية","Change wallpaper"),null,()->{
            prefs.edit().putBoolean("wallpaper",true).apply();palette();close();render(false);
            try{startActivity(new Intent(Intent.ACTION_SET_WALLPAPER));}
            catch(RuntimeException ex){tell(tr("غيّر الخلفية من إعدادات الهاتف","Change the wallpaper in phone settings"));}
        });
        section(l,tr("ألوان سول كيبورد","Soul Keyboard colors"));
        String[] names=ar?new String[]{"أسود","فضّي","حبر","فيروزي","أسود وذهبي","عنّابي"}
                          :new String[]{"Pure Black","Silver","Inkwell","Turquoise","Black & Gold","Burgundy"};
        int available=Math.min(d(520),root.getWidth())-d(32);
        float font=getResources().getConfiguration().fontScale;
        int columns=available>=3*d(Math.max(106,90*font))?3:available>=2*d(Math.max(90,78*font))?2:1;
        for(int i=0;i<colors.length;i+=columns){
            LinearLayout group=line(false);
            group.setBaselineAligned(false);
            for(int j=i;j<Math.min(i+columns,colors.length);j++){
                LinearLayout sample=themeTile(j,names[j]);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
                lp.setMargins(d(3),0,d(3),0);group.addView(sample,lp);
            }
            l.addView(group,-1,-2);space(l,7);
        }
        row(l,R.drawable.ic_undo_2,tr("اتباع مظهر النظام","Follow system theme"),null,()->{
            prefs.edit().putString("theme","auto").apply();palette();render(false);appearance();
        });
    }
    LinearLayout themeTile(int index,String name){
        int[] scheme=colors[index];
        LinearLayout sample=line(true);
        sample.setGravity(Gravity.CENTER);
        sample.setMinimumHeight(d(88));
        sample.setPadding(d(8),d(12),d(8),d(12));
        sample.setSelected(index==tone);
        sample.setContentDescription(name);
        GradientDrawable border=box(scheme[0],19);
        border.setStroke(d(index==tone?2:1),index==tone?ink:alpha(muted,100));
        sample.setBackground(border);
        // A bounded strip leaves equal space on both sides, including in RTL.
        LinearLayout strip=line(false);
        strip.setGravity(Gravity.CENTER);
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        strip.setBaselineAligned(false);
        for(int k:new int[]{1,3,4}){
            View swatch=new View(this);swatch.setBackground(box(scheme[k],7));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
            lp.setMargins(d(1),0,d(1),0);strip.addView(swatch,lp);
        }
        sample.addView(strip,d(63),d(23));space(sample,6);
        TextView caption=label(name,12,scheme[2]);
        caption.setGravity(Gravity.CENTER);caption.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        caption.setMaxLines(2);caption.setEllipsize(TextUtils.TruncateAt.END);
        sample.addView(caption,-1,-2);
        sample.setOnClickListener(v->{
            prefs.edit().putString("theme",tones[index]).apply();palette();render(false);appearance();
        });
        return sample;
    }
    void usageSheet(){
        LinearLayout help=sheet(tr("الترتيب حسب الاستخدام","Sort by usage"),.47f,null);
        section(help,tr("يساعد إذن الاستخدام على ترتيب التطبيقات الأكثر استخداماً في الأسفل. تبقى بيانات آخر ٢٨ يوماً على هاتفك. تقدر تتخطى الإذن وتغيّر الترتيب بأي وقت.",
            "Usage access puts your most-used apps near the bottom. The last 28 days of activity stay on this device. You can skip this step."));
        row(help,R.drawable.ic_clock,tr("فتح صلاحية الاستخدام","Open usage access"),null,()->{
            close();try{startActivityForResult(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),USAGE);}
            catch(RuntimeException e){tell(tr("الخيار غير متاح","Usage settings unavailable"));}
        });
        row(help,R.drawable.ic_check,tr("الاحتفاظ بالترتيب الحالي","Keep current order"),null,this::close);
    }
    void sorting(){
        LinearLayout l=sheet(tr("ترتيب التطبيقات","Arrange apps"),.49f,this::settings);
        row(l,R.drawable.ic_clock,tr("حسب الاستخدام","By usage"),null,()->{
            if(access()){close();reload(true);}else usageSheet();
        });
        row(l,R.drawable.ic_menu,tr("حسب الاسم","Alphabetical"),null,()->{
            List<Tile> order=new ArrayList<>();
            for(Tile t:items)if(!t.widget()&&!t.group()&&!t.pinned)order.add(t);
            alphabetize(order);close();page=0;edited();render(true);
        });
        row(l,R.drawable.ic_check,tr("تحديد عدة تطبيقات","Select multiple apps"),null,()->startSelection(null));
        section(l,tr("تبقى المجموعات والودجات والدوك بمكانها.","Folders, widgets and pinned apps keep their places in the order."));
    }
    void gestures(){
        LinearLayout l=sheet(tr("إيماءات السحب","Gestures"),.66f,this::settings);
        for(int action:new int[]{RIGHT,LEFT,UP}){
            Entry e=apps.get(prefs.getString("direction"+action,""));
            row(l,action==RIGHT?R.drawable.ic_arrow_right:action==LEFT?R.drawable.ic_arrow_left:R.drawable.ic_arrow_up,
                direction(action),e==null?tr("اختيار تطبيق","Choose app"):e.name,()->pick(action));
        }
        row(l,R.drawable.ic_arrow_down,tr("سحب للأسفل","Swipe down"),downLabel(prefs.getInt("down",DOWN_SEARCH)),this::downMenu);
        toggle(l,R.drawable.ic_swap,tr("عكس اتجاه الصفحات","Reverse page direction"),"mirror",false,()->render(false));
        section(l,tr("السحبة تنقلك للصفحة المجاورة أولاً. عند آخر صفحة يفتح التطبيق المعيّن فقط.","Swipes turn pages first. At the edge, only an assigned shortcut opens."));
    }
    void downMenu(){
        LinearLayout l=sheet(tr("سحب للأسفل","Swipe down"),.74f,this::gestures);
        int selectedMode=prefs.getInt("down",DOWN_SEARCH);
        for(int mode:new int[]{DOWN_NOTIFICATIONS,DOWN_TOOLS,DOWN_SEARCH,SPLIT_QUICK_RIGHT,SPLIT_QUICK_LEFT}){
            if(mode==SPLIT_QUICK_RIGHT)section(l,tr("تقسيم حسب جهة السحب","Split by starting side"));
            String detail=mode==DOWN_TOOLS?tr("الواي فاي والبلوتوث وبقية المفاتيح","Wi-Fi, Bluetooth and other controls")
                    :mode==DOWN_SEARCH?tr("التطبيقات أولاً، ثم الويب عند طلب البحث","Search apps first, then submit to search the web"):null;
            LinearLayout choice=row(l,mode==selectedMode?R.drawable.ic_check:mode==DOWN_SEARCH?R.drawable.ic_search:
                    mode==DOWN_TOOLS?R.drawable.ic_settings:mode==DOWN_NOTIFICATIONS?R.drawable.ic_menu:R.drawable.ic_swap,
                    downLabel(mode),detail,()->{
                prefs.edit().putInt("down",mode).apply();
                if(mode==DOWN_SEARCH||Panels.connected())gestures();else panelSettings();
            });
            choice.setSelected(mode==selectedMode);
        }
    }
    void panelSettings(){
        LinearLayout l=sheet(tr("فتح لوحات النظام","System panels"),.47f,this::gestures);
        section(l,getString(R.string.panel));
        row(l,R.drawable.ic_hand,tr("إعدادات تسهيل الاستخدام","Accessibility settings"),null,()->{close();openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS);});
        row(l,R.drawable.ic_search,tr("استخدام البحث بدلاً منها","Use search instead"),null,()->{prefs.edit().putInt("down",0).apply();close();});
    }
    void pick(int action){appList(action);}
    void search(){appList(SEARCH);}
    void appList(int action){
        boolean search=action==SEARCH;
        LinearLayout body=sheet(search?tr("بحث","Search"):direction(action),.76f,search?null:this::gestures);
        ScrollView scroll=(ScrollView)body.getParent();
        LinearLayout pane=(LinearLayout)scroll.getParent();
        pane.removeView(scroll);
        EditText field=new EditText(this);field.setSingleLine();field.setTextColor(ink);field.setHintTextColor(muted);
        field.setHint(search?tr("ابحث عن تطبيق أو في الويب","App or web search"):tr("اسم التطبيق","App name"));
        field.setBackground(box(key,18));field.setPadding(d(16),0,d(16),0);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        pane.addView(field,-1,d(54));space(pane,8);
        if(!search)row(pane,R.drawable.ic_undo_2,tr("إلغاء الاختصار","Unassign"),null,()->{
            prefs.edit().remove("direction"+action).apply();gestures();
        });
        ListView list=new ListView(this);
        list.setDivider(null);list.setVerticalScrollBarEnabled(false);
        pane.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        ArrayList<Entry> matches=new ArrayList<>();
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return matches.size();}
            public Entry getItem(int n){return matches.get(n);}
            public long getItemId(int n){return n;}
            public View getView(int n,View convert,ViewGroup parent){
                LinearLayout r=(LinearLayout)convert;
                if(r==null){
                    r=line(false);r.setPadding(d(10),d(10),d(10),d(10));
                    r.addView(new ImageView(Home.this),d(38),d(38));
                    TextView name=label("",16,ink);name.setPadding(d(14),0,d(14),0);
                    r.addView(name,new LinearLayout.LayoutParams(0,-2,1));
                }
                Entry e=getItem(n);
                ImageView im=(ImageView)r.getChildAt(0);
                TextView name=(TextView)r.getChildAt(1);
                im.clearColorFilter();
                if(e!=null){artwork.load(im,e,false);name.setText(e.name);}
                else{
                    im.setTag(null);im.setImageResource(R.drawable.ic_search);im.setColorFilter(ink);
                    name.setText(tr("البحث في الويب","Search the web"));
                }
                return r;
            }
        };
        list.setAdapter(adapter);
        Runnable update=()->{
            String q=normalize(field.getText().toString());
            matches.clear();
            for(Entry e:apps.values())if(e.search.contains(q))matches.add(e);
            if(search&&matches.isEmpty()&&!q.isEmpty())matches.add(null);
            adapter.notifyDataSetChanged();list.setSelection(0);
        };
        java.util.function.IntConsumer choose=n->{
            if(n<0||n>=matches.size())return;
            Entry e=matches.get(n);
            if(e==null)web(field.getText().toString());
            else if(search)launch(e.id);
            else{prefs.edit().putString("direction"+action,e.id).apply();gestures();}
        };
        list.setOnItemClickListener((p,v,i,id)->choose.accept(i));
        field.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable s){update.run();}
        });
        field.setOnEditorActionListener((v,id,ev)->{
            if((ev==null||ev.getAction()==KeyEvent.ACTION_DOWN)&&!field.getText().toString().trim().isEmpty())choose.accept(0);
            return true;
        });
        refreshResults=update;update.run();
        field.requestFocus();
        sheet.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        field.post(()->getSystemService(InputMethodManager.class).showSoftInput(field,InputMethodManager.SHOW_IMPLICIT));
    }
    void web(String text){
        if(text.trim().isEmpty())return;
        Uri url=new Uri.Builder().scheme("https").authority("www.google.com").path("/search").appendQueryParameter("q",text.trim()).build();
        try{startActivity(new Intent(Intent.ACTION_VIEW,url).addCategory(Intent.CATEGORY_BROWSABLE));close();}
        catch(RuntimeException e){tell(tr("لم يتم العثور على متصفح","No browser available"));}
    }
    void folder(Tile group){
        LinearLayout l=sheet("",Math.min(.68f,.09f+.145f*((group.apps.size()+2)/3)),null);
        GridLayout grid=new GridLayout(this);grid.setColumnCount(3);l.addView(grid,-1,-2);
        int w=(Math.min(d(520),root.getWidth())-d(36))/3;
        for(String id:new ArrayList<>(group.apps)){
            View v=appView(new Tile(id),w,d(98));
            v.setOnLongClickListener(a->{
                group.apps.remove(id);items.add(items.indexOf(group)+1,new Tile(id));
                close();edited();render(true);return true;
            });
            grid.addView(v,w,d(98));
        }
    }
    void startSelection(Tile t){
        close();selecting=true;chosen.clear();placing=0;
        if(t!=null)chosen.add(t);
        selectionBar();refreshGrid();
    }
    void selectionBar(){
        commands.removeAllViews();commands.setBackground(box(bg,20));commands.setPadding(d(6),0,d(6),0);
        commands.setVisibility(View.VISIBLE);
        equal(commands,button(tr("إلغاء","Cancel"),this::endSelection,false),46);
        String count=placing==0?tr("المحدد ","Selected ")+chosen.size():
                (placing<0?tr("اضغط قبل","Before…"):tr("اضغط بعد","After…"));
        TextView info=label(count,14,ink);info.setGravity(Gravity.CENTER);equal(commands,info,46);
        equal(commands,button(tr("خيارات","Options"),this::selectionMenu,true),46);
    }
    void endSelection(){
        close();selecting=false;placing=0;chosen.clear();commands.setVisibility(View.GONE);
        refreshGrid();board.flush();
    }
    void select(Tile t){
        if(placing!=0){
            if(chosen.contains(t)||t.page==DOCK){tell(tr("اختر مكاناً آخر في الشبكة","Choose another grid tile"));return;}
            for(Tile a:chosen)a.pinned=false;
            place(items,chosen,t,placing>0);
            completeAction(chosen.iterator().next());return;
        }
        if(!chosen.add(t))chosen.remove(t);
        selectionBar();render(false);
    }
    void completeAction(Tile target){
        edited();endSelection();
        if(target!=null&&target.page!=DOCK&&target.page!=page){page=target.page;render(false);}
    }
    void alphabetize(Collection<Tile> selectedTiles){
        Collator collator=Collator.getInstance();
        List<Tile> sorted=new ArrayList<>(selectedTiles);
        sorted.sort((a,b)->{
            Entry x=apps.get(a.apps.get(0)),y=apps.get(b.apps.get(0));
            return collator.compare(x==null?"":x.name,y==null?"":y.name);
        });
        ArrayList<Integer> positions=new ArrayList<>();
        for(int i=0;i<items.size();i++)if(selectedTiles.contains(items.get(i)))positions.add(i);
        for(int i=0;i<positions.size();i++)items.set(positions.get(i),sorted.get(i));
    }
    void selectionMenu(){
        LinearLayout l=sheet(tr("ترتيب المحدد","Arrange selection"),.59f,null);
        row(l,R.drawable.ic_check,tr("تحديد تطبيقات الصفحة","Select apps on page"),null,()->{
            for(Tile t:items)if(t.page==page&&!t.widget())chosen.add(t);
            placing=0;close();selectionBar();render(false);
        });
        if(chosen.isEmpty())return;
        boolean canGroup=chosen.size()>=2;
        for(Tile t:chosen)if(t.widget())canGroup=false;
        if(canGroup){
            row(l,R.drawable.ic_shapes,tr("جمع بمجلد","Group into folder"),null,()->completeAction(combine(items,chosen)));
            row(l,R.drawable.ic_menu,tr("ترتيب المحدد أبجدياً","Sort selected by name"),null,()->{
                alphabetize(chosen);completeAction(null);
            });
        }
        row(l,R.drawable.ic_swap,tr("نقل بجانب تطبيق","Move next to an app"),tr("اختر الجهة، ثم اضغط على موقع بالشبكة","Choose a side, then tap a grid tile"),null);
        buttonRow(l,new String[]{tr("قبله","Before"),tr("بعده","After")},-1,i->{
            placing=i==0?-1:1;close();selectionBar();
        });
        buttonRow(l,new String[]{tr("إلى البداية","To start"),tr("إلى النهاية","To end")},-1,i->{
            List<Tile> group=new ArrayList<>();
            for(Tile t:items)if(chosen.contains(t)){t.pinned=false;group.add(t);}
            items.removeAll(group);items.addAll(i==0?0:items.size(),group);
            completeAction(group.get(0));
        });
    }
    void options(Tile a){
        if(!items.contains(a))return;
        Entry e=a.apps.isEmpty()?null:apps.get(a.apps.get(0));
        LinearLayout l=sheet(a.widget()?tr("حجم الودجت","Widget size"):a.group()?tr("تعديل المجموعة","Edit folder"):e==null?tr("تعديل","Edit"):e.name,.56f,null);
        if(a.page!=DOCK){
            TextView count=label(a.w+" × "+a.h,20,ink);count.setGravity(Gravity.CENTER);l.addView(count,-1,d(38));
            Runnable update=()->{
                edited();
                count.setText(String.format(Locale.ROOT,"%d × %d",a.w,a.h));
            };
            if(!a.widget())buttonRow(l,new String[]{"1 × 1","2 × 1","1 × 2","2 × 2"},-1,i->{
                resize(a,1+i%2,1+i/2);update.run();
            });
            for(boolean horizontal:new boolean[]{true,false}){
                LinearLayout r=line(false);
                String axis=horizontal?tr("العرض","Width"):tr("الارتفاع","Height");
                r.addView(label(axis,16,ink),new LinearLayout.LayoutParams(0,-2,1));
                for(int sign:new int[]{-1,1}){
                    TextView b=button(sign<0?"−":"+",()->{
                        resize(a,a.w+(horizontal?sign:0),a.h+(horizontal?0:sign));update.run();
                    },false);
                    b.setTextSize(21);b.setContentDescription(axis+(sign<0?" −":" +"));
                    r.addView(b,d(62),d(44));r.addView(new Space(this),d(6),1);
                }
                l.addView(r,-1,d(50));
            }
            space(l,6);
        }
        if(a.widget())row(l,R.drawable.ic_undo_2,tr("إزالة الودجت","Remove widget"),null,()->{
            items.remove(a);hosts.remove(a.widget);release(a.widget);close();edited();render(true);
        });
        if(a.group())row(l,R.drawable.ic_shapes,tr("فك المجموعة","Ungroup"),null,()->{
            split(items,a);edited();close();render(true);
        });
        if(dockEnabled&&!a.widget())row(l,R.drawable.ic_home_line,a.pinned?tr("إرجاع للشبكة","Move to grid"):tr("تثبيت بالدوك","Pin to dock"),null,()->{
            if(!a.pinned&&dockItems.size()>=MAX_PINS){
                tell(tr("الدوك ممتلئ. اسحب الأيقونة لطرف أيقونة مثبتة لتبديلها.","Dock full. Drag to the edge of a pinned icon to replace it."));return;
            }
            a.pinned=!a.pinned;close();edited();render(false);
            if(!a.pinned&&page!=a.page){page=a.page;render(false);}
        });
        row(l,R.drawable.ic_check,tr("تحديد عدة عناصر","Select multiple"),null,()->startSelection(a));
        row(l,R.drawable.ic_settings,tr("إعدادات سول","Soul settings"),null,this::settings);
        section(l,tr("اسحب من الزاوية العلوية بعد الضغط المطوّل لتغيير الحجم. توقّف في الوسط للتجميع أو عند الطرف لإفساح مكان.",
                "Hold an upper end corner to resize. Hover over the center to group or the edge to insert."));
    }
    int span(AppWidgetProviderInfo info,boolean x){
        int target=0;
        if(Build.VERSION.SDK_INT>=31)target=x?info.targetCellWidth:info.targetCellHeight;
        if(target<=0)target=cells(x?info.minWidth:info.minHeight,x?cw:ch);
        return clamp(target,x?cols:rows);
    }
    int limit(AppWidgetProviderInfo p,boolean x,int proposed,int original){
        int minPx=x?p.minResizeWidth:p.minResizeHeight;
        if(minPx<=0)minPx=x?p.minWidth:p.minHeight;
        int maxPx=Build.VERSION.SDK_INT>=31?(x?p.maxResizeWidth:p.maxResizeHeight):0;
        boolean resizable=(p.resizeMode&(x?AppWidgetProviderInfo.RESIZE_HORIZONTAL:AppWidgetProviderInfo.RESIZE_VERTICAL))!=0;
        return widgetSpan(proposed,original,x?cols:rows,x?cw:ch,minPx,maxPx,resizable);
    }
    AppWidgetProviderInfo widgetInfo(int id){
        try{return wm.getAppWidgetInfo(id);}catch(RuntimeException ignored){return null;}
    }
    void resize(Tile t,int w,int h){
        if(t.widget()){
            AppWidgetProviderInfo p=widgetInfo(t.widget);if(p==null)return;
            w=limit(p,true,w,t.w);h=limit(p,false,h,t.h);
        }else{w=clamp(w,cols);h=clamp(h,rows);}
        if(w==t.w&&h==t.h)return;
        t.w=w;t.h=h;arrange(items,cols,rows,dockEnabled);page=Math.max(0,t.page);
        render(true);
        if(board.sizing)board.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }
    View widgetView(Tile t,int w,int h){
        AppWidgetProviderInfo p=widgetInfo(t.widget);
        if(p!=null)try{
            WidgetHost.FullView v=(WidgetHost.FullView)hosts.get(t.widget);
            if(v==null){v=(WidgetHost.FullView)host.createView(this,t.widget,p);hosts.put(t.widget,v);}
            if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);
            v.setContentDescription(p.loadLabel(pm));
            v.sendSize(w,h);return v;
        }catch(RuntimeException ignored){}
        TextView fallback=label(tr("الودجت غير متاح","Widget unavailable"),14,ink);
        fallback.setBackground(box(key,23));fallback.setGravity(Gravity.CENTER);
        fallback.setOnClickListener(v->options(t));return fallback;
    }
    void widgets(){
        LinearLayout body=sheet(tr("الودجات","Widgets"));
        TreeMap<String,ArrayList<AppWidgetProviderInfo>> groups=new TreeMap<>(Collator.getInstance());
        List<AppWidgetProviderInfo> providers;
        try{providers=wm.getInstalledProviders();}
        catch(RuntimeException ex){providers=Collections.emptyList();}
        for(AppWidgetProviderInfo p:providers){
            if((p.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)==0)continue;
            String name=p.provider.getPackageName();
            try{name=pm.getApplicationLabel(pm.getApplicationInfo(p.provider.getPackageName(),0)).toString();}catch(Exception ignored){}
            String k=name+"\n"+p.provider.getPackageName();
            groups.computeIfAbsent(k,a->new ArrayList<>()).add(p);
        }
        if(groups.isEmpty())section(body,tr("ماكو ودجات متاحة","No widgets available"));
        for(Map.Entry<String,ArrayList<AppWidgetProviderInfo>> item:groups.entrySet()){
            String name=item.getKey().split("\n")[0];
            ArrayList<AppWidgetProviderInfo> group=item.getValue();
            LinearLayout line=row(body,0,name,String.valueOf(group.size()),()->widgetGroup(name,group));
            ImageView mark=new ImageView(this);
            try{mark.setImageDrawable(group.get(0).loadIcon(this,0));}catch(RuntimeException ignored){}
            line.addView(mark,0,new LinearLayout.LayoutParams(d(38),d(38)));
        }
    }
    void widgetGroup(String name,ArrayList<AppWidgetProviderInfo> examples){
        LinearLayout list=sheet(name,.71f,this::widgets);

        for(AppWidgetProviderInfo p:examples){
            int a=span(p,true),b=span(p,false);
            String title=p.provider.getShortClassName();
            try{title=p.loadLabel(pm);}catch(RuntimeException ignored){}
            LinearLayout card=line(true);card.setPadding(d(12),d(12),d(12),d(12));card.setBackground(box(key,22));
            card.addView(label(title+"  ·  "+a+" × "+b,16,ink),-1,-2);space(card,10);
            float ratio=Math.min(1f,Math.min((Math.min(d(520),root.getWidth())-d(60))/(float)(a*cw),d(260)/(float)(b*ch)));
            int width=Math.max(1,Math.round(a*cw*ratio));
            int height=Math.max(1,Math.round(b*ch*ratio));
            FrameLayout preview=new FrameLayout(this);preview.setBackground(box(bg,18));preview.setClipToOutline(true);
            View example=null;
            if(Build.VERSION.SDK_INT>=35)try{
                RemoteViews generated=wm.getWidgetPreview(p.provider,p.getProfile(),AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
                if(generated!=null)example=generated.apply(this,preview);
            }catch(RuntimeException ignored){}
            if(example==null&&Build.VERSION.SDK_INT>=31&&p.previewLayout!=0)try{
                example=new RemoteViews(p.provider.getPackageName(),p.previewLayout).apply(this,preview);
            }catch(RuntimeException ignored){}
            if(example==null){
                ImageView im=new ImageView(this);im.setScaleType(ImageView.ScaleType.FIT_CENTER);
                im.setAdjustViewBounds(true);
                Drawable img=null;
                try{img=p.loadPreviewImage(this,0);}catch(RuntimeException ignored){}
                if(img==null){
                    try{img=p.loadIcon(this,0);}catch(RuntimeException ignored){}
                    im.setScaleType(ImageView.ScaleType.CENTER_INSIDE);im.setPadding(0,height/5,0,height/5);
                    card.addView(label(tr("لم يوفّر التطبيق معاينة","No provider preview"),12,muted),-1,-2);
                }
                im.setImageDrawable(img);example=im;
            }
            preview.addView(example,-1,-1);
            View touch=new View(this);touch.setOnClickListener(v->beginWidget(p));preview.addView(touch,-1,-1);
            card.addView(preview,Math.max(1,width),height);
            card.setOnClickListener(v->beginWidget(p));
            list.addView(card,-1,-2);space(list,12);
        }
    }
    void release(int id){
        if(id>=0)try{host.deleteAppWidgetId(id);}catch(RuntimeException ignored){}
    }
    void abandon(){
        release(pending);pending=-1;
    }
    void beginWidget(AppWidgetProviderInfo provider){
        if(pending>=0)return;
        close();
        try{
            pending=host.allocateAppWidgetId();
            if(wm.bindAppWidgetIdIfAllowed(pending,provider.getProfile(),provider.provider,null))configureWidget();
            else startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                  .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pending)
                  .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,provider.provider)
                  .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE,provider.getProfile()),BIND);
        }catch(RuntimeException e){abandon();tell(tr("تعذّر ربط الودجت","Widget binding failed"));}
    }
    void configureWidget(){
        AppWidgetProviderInfo p=widgetInfo(pending);
        if(p==null){abandon();return;}
        if(p.configure==null)putWidget();
        else try{host.startAppWidgetConfigureActivityForResult(this,pending,0,CONFIG,null);}
        catch(RuntimeException e){abandon();tell(tr("تعذّر فتح إعدادات الودجت","Widget setup unavailable"));}
    }
    void putWidget(){
        AppWidgetProviderInfo p=widgetInfo(pending);
        if(p==null){abandon();return;}
        if(cw==0){if(!isFinishing()&&!isDestroyed())board.postDelayed(this::putWidget,40);return;}
        Tile t=new Tile();t.widget=pending;t.w=span(p,true);t.h=span(p,false);
        pending=-1;int index=0;
        while(index<items.size()&&items.get(index).page<page)index++;
        if(page==0)index=Math.min(items.size(),cols);
        items.add(index,t);arrange(items,cols,rows,dockEnabled);page=t.page;
        edited();render(true);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==DEFAULT){if(firstSetup)root.post(()->{if(!isDestroyed())offerUsage();});return;}
        if(request==USAGE){if(access()){prefs.edit().putBoolean("sortWhenReady",true).apply();reload(true);}return;}
        if((request!=BIND&&request!=CONFIG)||pending<0)return;
        if(result!=RESULT_OK){abandon();return;}
        if(request==BIND)configureWidget();else putWidget();
    }
}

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
    AppWidgetHost host;
    AppWidgetManager wm;
    final HashMap<Integer,AppWidgetHostView> hosts=new HashMap<>();
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler handler=new Handler(Looper.getMainLooper());
    final ArrayList<Tile> items=new ArrayList<>();
    final LinkedHashMap<String,Entry> apps=new LinkedHashMap<>();
    final HashMap<Tile,View> views=new HashMap<>();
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
        Drawable image;
        long usage;
        int priority;
        Entry(LauncherActivityInfo a,long serial){
            info=a; name=a.getLabel().toString(); pkg=a.getComponentName().getPackageName();
            id=serial+"|"+a.getComponentName().flattenToString();
        }
    }

    void palette(){
        String mode=prefs.getString("theme","auto");
        light=mode.equals("silver") || (mode.equals("auto") &&
                (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)!=Configuration.UI_MODE_NIGHT_YES);
        bg=light?0xffbfc4cb:0xff000000;
        key=light?0xffe2e5e9:0xff17191c;
        ink=light?0xff24282d:0xfff4f5f7;
        muted=light?0xff565d65:0xffb1b5bb;
        selected=light?0xff8e99a5:0xff5b6169;
        onSelected=light?0xff11151a:0xffffffff;
        getWindow().setNavigationBarColor(bg);
        getWindow().setStatusBarColor(bg);
        int flags=light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:0;
        if(light && Build.VERSION.SDK_INT>=26)flags|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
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
        wm=AppWidgetManager.getInstance(this);host=new AppWidgetHost(this,1510);
        pending=state==null?-1:state.getInt("pending",-1);
        palette();
        root=new FrameLayout(this);root.setBackgroundColor(bg);
        board=new Board();root.addView(board,-1,-1);
        dots=line(false);dots.setGravity(Gravity.CENTER);
        root.addView(dots,new FrameLayout.LayoutParams(-1,d(32),Gravity.BOTTOM));
        ghost=new ImageView(this);ghost.setVisibility(View.GONE);ghost.setAlpha(.89f);root.addView(ghost);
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
            if(loaded) render(false);
        });
        setContentView(root);
        restore();
        IntentFilter changes=new IntentFilter();
        changes.addAction(Intent.ACTION_PACKAGE_ADDED); changes.addAction(Intent.ACTION_PACKAGE_REMOVED);
        changes.addAction(Intent.ACTION_PACKAGE_CHANGED); changes.addDataScheme("package");
        if(Build.VERSION.SDK_INT>=33)registerReceiver(packages,changes,Context.RECEIVER_EXPORTED);
        else registerReceiver(packages,changes);
        registered=true;
        board.setOnLongClickListener(v->{settings();return true;});
        board.setContentDescription(tr("الشاشة الرئيسية، ضغط مطول للإعدادات","Home, hold for settings"));
        if(!prefs.getBoolean("homePrompt",false)){
            prefs.edit().putBoolean("homePrompt",true).apply();
            root.post(()->{ if(!isFinishing()&&pending<0) defaultHome(false); });
        }
    }
    void dimensions(){
        cols=Math.max(4,Math.min(8,board.getWidth()/d(81)));
        int height=Math.max(1,board.getHeight()-d(46));
        rows=Math.max(2,Math.min(9,height/d(101)));
        cw=Math.max(1,board.getWidth()/cols); ch=Math.max(1,height/rows);
        startTop=d(8);
    }
    void defaultHome(boolean manual){
        try{
            if(Build.VERSION.SDK_INT>=29){
                RoleManager m=getSystemService(RoleManager.class);
                if(m!=null && m.isRoleAvailable(RoleManager.ROLE_HOME)){
                    if(m.isRoleHeld(RoleManager.ROLE_HOME)){
                        if(manual)tell(tr("سول هو المشغّل الافتراضي","Soul is your default home"));
                        return;
                    }
                    startActivityForResult(m.createRequestRoleIntent(RoleManager.ROLE_HOME),DEFAULT);
                    return;
                }
            }
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        }catch(RuntimeException e){openSettings(Settings.ACTION_HOME_SETTINGS);}
    }
    void openSettings(String action){
        try{startActivity(new Intent(action));}catch(RuntimeException e){tell(tr("الخيار غير متاح","Unavailable on this device"));}
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putInt("pending",pending);super.onSaveInstanceState(out);}
    @Override protected void onStart(){super.onStart();active=true;try{host.startListening();}catch(RuntimeException ignored){}
        reload(false);
    }
    @Override protected void onStop(){
        active=false; board.cancelDrag();
        try{host.stopListening();}catch(RuntimeException ignored){} super.onStop();
    }
    @Override protected void onDestroy(){
        epoch++; close();worker.shutdownNow(); handler.removeCallbacksAndMessages(null);
        if(registered)unregisterReceiver(packages);
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);setIntent(i);close();board.cancelDrag();
        if(page!=0){page=0;render(true);}
    }
    @Override public void onBackPressed(){ if(board.dragging)board.cancelDrag();else if(page!=0){page=0;render(true);} }
    final Runnable refresh=()->reload(false);
    final BroadcastReceiver packages=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(i.getBooleanExtra(Intent.EXTRA_REPLACING,false) && Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction()))return;
            handler.removeCallbacks(refresh); handler.postDelayed(refresh,420);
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
    int rank(String p,String dial){
        if(p.equals(dial)||p.endsWith(".dialer")||p.endsWith(".contacts.dialer"))return 0;
        if(p.endsWith(".camera")||p.endsWith(".camera2")||p.equals("com.google.android.GoogleCamera"))return 1;
        if(p.equals("org.telegram.messenger")||p.equals("org.telegram.messenger.web"))return 2;
        if(p.equals("com.whatsapp")||p.equals("com.whatsapp.w4b"))return 3;
        return 4;
    }
    void reload(boolean reorder){
        if(isDestroyed())return;
        final boolean sortNow=reorder || prefs.getBoolean("sortWhenReady",false);
        int token=++epoch;
        worker.execute(()->{
            ArrayList<Entry> all=new ArrayList<>();
            UserManager users=getSystemService(UserManager.class);
            String dial="";
            try{dial=getSystemService(android.telecom.TelecomManager.class).getDefaultDialerPackage();}catch(RuntimeException ignored){}
            Map<String,UsageStats> recent=stats();
            HashSet<Long> scanned=new HashSet<>();
            for(UserHandle user:users.getUserProfiles()){
                try{
                    if(!user.equals(android.os.Process.myUserHandle())&&(!users.isUserUnlocked(user)||users.isQuietModeEnabled(user)))continue;
                    long serial=users.getSerialNumberForUser(user);
                    List<LauncherActivityInfo> found=launcher.getActivityList(null,user);
                    if(found==null || found.isEmpty())continue;
                    scanned.add(serial);
                    for(LauncherActivityInfo a:found){
                        if(a.getComponentName().getPackageName().equals(getPackageName()))continue;
                        try{
                            Entry e=new Entry(a,serial);e.priority=rank(e.pkg,dial);
                            UsageStats u=recent.get(e.pkg);
                            if(u!=null&&user.equals(android.os.Process.myUserHandle()))e.usage=u.getTotalTimeInForeground();
                            all.add(e);
                        }catch(RuntimeException ignored){}
                    }
                }catch(RuntimeException ignored){}
            }
            Collator sort=Collator.getInstance();
            all.sort((a,b)->{
                int x=Integer.compare(a.priority,b.priority); if(x!=0)return x;
                x=Long.compare(b.usage,a.usage);
                return x!=0?x:sort.compare(a.name,b.name);
            });
            runOnUiThread(()->{
                if(isDestroyed()||token!=epoch)return;
                if(board.dragging||board.held!=null){refreshWaiting=true;return;}
                if(all.isEmpty()&&!items.isEmpty())return;
                apps.clear();for(Entry e:all)apps.put(e.id,e);
                synchronize(scanned,sortNow);
                if(sortNow)prefs.edit().remove("sortWhenReady").apply();
                loaded=true;save();render(false);
            });
        });
    }
    void synchronize(Set<Long> scanned,boolean reorder){
        LinkedHashSet<String> missing=new LinkedHashSet<>(apps.keySet());
        Iterator<Tile> iter=items.iterator();
        while(iter.hasNext()){
            Tile t=iter.next();
            if(t.widget())continue;
            Iterator<String> iter2=t.apps.iterator();
            while(iter2.hasNext()){
                String id=iter2.next();
                if(missing.remove(id))continue;
                try{ if(scanned.contains(Long.parseLong(id.substring(0,id.indexOf('|')))))iter2.remove(); }
                catch(RuntimeException ex){iter2.remove();}
            }
            if(t.apps.isEmpty())iter.remove();
        }
        for(String id:missing)items.add(new Tile(id));
        if(reorder){
            HashMap<String,Integer> order=new HashMap<>();
            for(String id:apps.keySet())order.put(id,order.size());
            ArrayList<Tile> single=new ArrayList<>();
            for(Tile t:items)if(!t.widget()&&!t.group())single.add(t);
            single.sort(Comparator.comparingInt(t->order.getOrDefault(t.apps.get(0),Integer.MAX_VALUE)));
            int j=0;
            for(int i=0;i<items.size();i++)if(!items.get(i).widget()&&!items.get(i).group())items.set(i,single.get(j++));
            page=0;
        }
    }
    void save(){
        org.json.JSONArray data=new org.json.JSONArray();
        for(Tile t:items)data.put(new org.json.JSONArray().put(t.w).put(t.h).put(t.widget).put(new org.json.JSONArray(t.apps)));
        prefs.edit().putString("tiles",data.toString()).apply();
    }
    void restore(){
        try{
            org.json.JSONArray data=new org.json.JSONArray(prefs.getString("tiles","[]"));
            for(int i=0;i<data.length();i++){
                org.json.JSONArray row=data.optJSONArray(i);if(row==null)continue;
                Tile t=new Tile();t.w=clamp(row.optInt(0,1),10);t.h=clamp(row.optInt(1,1),10);
                t.widget=row.optInt(2,-1);
                org.json.JSONArray ids=row.optJSONArray(3);
                if(ids!=null)for(int k=0;k<ids.length();k++)t.apps.add(ids.getString(k));
                if(t.widget()||!t.apps.isEmpty())items.add(t);
            }
        }catch(org.json.JSONException ignored){}
    }

    Drawable image(Entry e){
        if(e==null)return null;
        if(e.image==null)try{e.image=e.info.getBadgedIcon(0);}catch(RuntimeException ignored){}
        if(e.image==null)return pm.getDefaultActivityIcon();
        Drawable.ConstantState s=e.image.getConstantState();
        return s==null?e.image:s.newDrawable(getResources());
    }
    void launch(String id){
        Entry a=apps.get(id);
        if(a==null){tell(tr("التطبيق غير متاح","App unavailable"));return;}
        try{launcher.startMainActivity(a.info.getComponentName(),a.info.getUser(),null,null);close();}
        catch(RuntimeException e){tell(tr("تعذّر فتح التطبيق","Could not launch app"));reload(false);}
    }
    int width(Tile a){return Math.min(a.w,cols)*cw;}
    int height(Tile a){return Math.min(a.h,rows)*ch;}
    int left(Tile a){return rtl()?board.getWidth()-a.x*cw-width(a):a.x*cw;}
    int top(Tile a){return startTop+a.y*ch;}

    View appView(Tile t,int w,int h){
        LinearLayout l=line(true);l.setGravity(Gravity.CENTER);
        int size=Math.min(Math.min(w-d(12),h-d(28)),d(56*Math.max(t.w,t.h)));
        size=Math.max(1,size);
        if(t.group()){
            GridLayout preview=new GridLayout(this);preview.setColumnCount(2);
            preview.setBackground(box(key,17));int pad=d(4);
            preview.setPadding(pad,pad,pad,pad);
            for(int i=0;i<Math.min(4,t.apps.size());i++){
                ImageView im=new ImageView(this);im.setPadding(d(2),d(2),d(2),d(2));
                im.setImageDrawable(image(apps.get(t.apps.get(i))));
                preview.addView(im,Math.max(1,(size-2*pad)/2),Math.max(1,(size-2*pad)/2));
            }
            l.addView(preview,size,size);
            l.addView(new Space(this),1,d(22));
            l.setContentDescription(tr("مجموعة، ","Folder, ")+t.apps.size());
        }else{
            Entry a=apps.get(t.apps.get(0));
            ImageView im=new ImageView(this); im.setImageDrawable(a==null?pm.getDefaultActivityIcon():image(a));
            if(t.w!=t.h){
                FrameLayout f=new FrameLayout(this);f.setBackground(box(key,22));
                f.addView(im,new FrameLayout.LayoutParams(size,size,Gravity.CENTER));
                l.addView(f,Math.max(1,w-d(12)),Math.max(1,h-d(29)));
            }else l.addView(im,size,size);
            TextView name=label(a==null?tr("متوقف","Paused"):a.name,12,ink);
            name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);name.setGravity(Gravity.CENTER);
            name.setPadding(d(3),0,d(3),0);l.addView(name,-1,d(22));
        }
        l.setOnClickListener(v->{if(t.group())folder(t);else launch(t.apps.get(0));});
        l.setOnLongClickListener(v->{options(t);return true;});
        return l;
    }
    void render(boolean animate){
        if(cw<=0 || !loaded)return;
        pages=pack(items,cols,rows);
        page=Math.max(0,Math.min(page,pages-1));
        HashMap<Tile,View> old=new HashMap<>(views);
        board.removeAllViews();views.clear();
        for(Tile a:items){
            if(a.page!=page)continue;
            int w=width(a),h=height(a);
            View child=a.widget()?widgetView(a,w,h):appView(a,w,h);
            views.put(a,child);
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(w,h,Gravity.TOP|Gravity.LEFT);
            lp.leftMargin=left(a);lp.topMargin=top(a);
            board.addView(child,lp);
            if(board.dragging && a==board.held && !board.sizing)child.setVisibility(View.INVISIBLE);
            View prior=old.get(a);
            if(animate&&prior!=null&&prior.getWidth()>0){
                child.setTranslationX(prior.getX()-left(a));
                child.setTranslationY(prior.getY()-top(a));
                child.animate().translationX(0).translationY(0).setDuration(170).start();
            }
        }
        dots.removeAllViews();
        if(pages>1)for(int p=0;p<pages;p++){
            if(pages>13 && Math.abs(p-page)>4&&p!=0&&p!=pages-1)continue;
            View dot=new View(this);dot.setBackground(box(p==page?ink:muted,4));
            dot.setAlpha(p==page?1f:.46f);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(p==page?16:5),d(5));
            lp.setMargins(d(3),0,d(3),0);dots.addView(dot,lp);
        }
        dots.setContentDescription((page+1)+" / "+pages);
    }
    void turn(int delta){
        if(page+delta<0||page+delta>=pages)return;
        page+=delta;render(false);
        board.animate().cancel();
        board.setTranslationX((rtl()?-1:1)*delta*board.getWidth()*.19f);
        board.setAlpha(.62f);
        board.animate().translationX(0).alpha(1f).setDuration(205).start();
    }
    void performSwipe(float dx,float dy,float x){
        int action=swipe(dx<0,Math.abs(dx)>Math.abs(dy),dy<0,rtl(),page,pages,x>board.getWidth()/2f,
                prefs.getInt("down",0),sheet!=null);
        switch(action){
            case NEXT:turn(1);return;
            case BACK:turn(-1);return;
            case UP:case LEFT:case RIGHT:
                String target=prefs.getString("direction"+action,"");
                if(!target.isEmpty()&&apps.containsKey(target))launch(target);
                else pick(action);
                return;
            case SEARCH: search();return;
            case QUICK:case ALERTS:
                if(!Panels.show(action==QUICK))panelSettings();return;
        }
    }

    final class Board extends FrameLayout {
        float x0,y0;
        boolean stopped,dragging,sizing,swiping,moved,longHeld;
        Tile held,hover,combine;
        int fromPage,fromW,fromH,edge;
        boolean after,center;
        final ArrayList<Tile> before=new ArrayList<>();
        final int slop=ViewConfiguration.get(Home.this).getScaledTouchSlop();
        Board(){super(Home.this);setClickable(true);setMotionEventSplittingEnabled(false);}
        Tile hit(float x,float y){
            for(Tile a:items)if(page==a.page && x>=left(a)&&x<left(a)+width(a)&&y>=top(a)&&y<top(a)+height(a))return a;
            return null;
        }
        final Runnable hold=()->{
            if(stopped||swiping||sheet!=null||!active)return;
            longHeld=true;
            MotionEvent cancelled=MotionEvent.obtain(SystemClock.uptimeMillis(),SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,x0,y0,0);
            super.dispatchTouchEvent(cancelled);
            cancelled.recycle();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if(held==null){settings();return;}
            fromPage=page;fromW=held.w;fromH=held.h;
            before.clear();before.addAll(items);
            dragging=true;
            View child=views.get(held);if(child==null){dragging=false;return;}
            if(!sizing){
                int w=child.getWidth(),h=child.getHeight();
                if(w<=0||h<=0){dragging=false;return;}
                Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                child.draw(new Canvas(bitmap));ghost.setImageBitmap(bitmap);
                ghost.setLayoutParams(new FrameLayout.LayoutParams(w,h,Gravity.LEFT|Gravity.TOP));
                ghost.setVisibility(VISIBLE);position(x0,y0);
                child.setVisibility(INVISIBLE);
            }
        };
        void position(float x,float y){
            ghost.setTranslationX(x-width(held)/2f);
            ghost.setTranslationY(y-height(held)/2f-d(12));
        }
        final Runnable over=()->{
            if(!dragging||sizing||hover==null||hover==held)return;
            if(center && !held.widget() && !held.group() && !hover.widget()){
                combine=hover;View h=views.get(hover);
                if(h!=null){h.animate().scaleX(.83f).scaleY(.83f).setDuration(125).start();performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
            }else{
                move(items,held,hover,after,false);render(true);
            }
        };
        final Runnable flip=()->{
            if(!dragging||sizing||edge==0)return;
            int next=page+edge;
            if(next>=0&&next<pages){
                clearHover();page=next;render(false);
                handler.postDelayed(this::repeatEdge,650);
            }
        };
        void repeatEdge(){if(edge!=0&&dragging)flip.run();}
        void clearHover(){
            handler.removeCallbacks(over);
            if(combine!=null){
                View v=views.get(combine);if(v!=null)v.animate().scaleX(1).scaleY(1).setDuration(130).start();
            }
            hover=combine=null;
        }
        void drag(float x,float y){
            if(!moved&&Math.hypot(x-x0,y-y0)<slop)return;
            moved=true;
            if(sizing){
                int w=fromW+Math.round((rtl()?-1:1)*(x-x0)/cw);
                int h=fromH+Math.round((y0-y)/ch);
                resize(held,w,h);
                return;
            }
            position(x,y);
            int dir=(x<d(18)?-1:x>getWidth()-d(18)?1:0)*(rtl()?-1:1);
            if(edge!=dir){edge=dir;handler.removeCallbacks(flip);if(edge!=0)handler.postDelayed(flip,540);}
            if(edge!=0){clearHover();return;}
            Tile t=hit(x,y);
            if(t==null||t==held){clearHover();return;}
            float rx=(x-left(t))/width(t),ry=(y-top(t))/height(t);
            boolean merge=rx>.23f&&rx<.77f&&ry>.18f&&ry<.78f&&!held.widget()&&!held.group()&&!t.widget();
            boolean end=rtl()?rx<.5f:rx>.5f;
            if(hover!=t||center!=merge||(!merge&&end!=after)){
                clearHover();hover=t;after=end;center=merge;handler.postDelayed(over,merge?440:240);
            }
        }
        void cancelDrag(){finish(false);}
        void finish(boolean commit){
            handler.removeCallbacks(hold);handler.removeCallbacks(flip);edge=0;
            if(dragging){
                if(commit&&moved){
                    if(combine!=null)move(items,held,combine,false,true);
                    else if(!sizing&&held.page!=page){
                        Tile last=null;
                        for(Tile a:items)if(a.page==page&&a!=held)last=a;
                        if(last!=null)move(items,held,last,true,false);
                    }
                }else{
                    items.clear();items.addAll(before);
                    held.w=fromW;held.h=fromH;page=fromPage;
                }
                clearHover();dragging=false;
                ghost.setVisibility(GONE);ghost.setImageDrawable(null);
                if(commit&&moved){pack(items,cols,rows);page=held.page;save();}
                render(false);
                if(commit&&!moved)options(held);
                before.clear();
            }
            stopped=true;swiping=false;held=null;longHeld=false;sizing=false;
            if(refreshWaiting){refreshWaiting=false;handler.post(refresh);}
        }
        @Override public boolean dispatchTouchEvent(MotionEvent ev){
            float x=ev.getX(),y=ev.getY();
            int act=ev.getActionMasked();
            if(act==MotionEvent.ACTION_DOWN){
                x0=x; y0=y; moved=stopped=swiping=longHeld=false;
                held=hit(x,y);
                sizing=held!=null && (rtl()?x-left(held)<d(23):left(held)+width(held)-x<d(23)) &&
                        y-top(held)<d(24);
                handler.postDelayed(hold,Math.max(340,ViewConfiguration.getLongPressTimeout()-80));
            }else if(act==MotionEvent.ACTION_CANCEL||act==MotionEvent.ACTION_POINTER_DOWN){
                finish(false);return super.dispatchTouchEvent(ev);
            }
            if(stopped)return true;
            if(act==MotionEvent.ACTION_MOVE){
                if(dragging){drag(x,y);return true;}
                if(longHeld)return true;
                if(Math.hypot(x-x0,y-y0)>slop){
                    handler.removeCallbacks(hold);
                    if(!swiping&&held!=null&&held.widget()&&Math.abs(y-y0)>Math.abs(x-x0))return super.dispatchTouchEvent(ev);
                    if(!swiping){
                        MotionEvent stop=MotionEvent.obtain(ev);stop.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(stop);stop.recycle();
                        swiping=true;
                    }
                }
                if(swiping)return true;
            }
            if(act==MotionEvent.ACTION_UP){
                handler.removeCallbacks(hold);
                if(dragging||longHeld){finish(true);return true;}
                if(swiping){
                    if(Math.max(Math.abs(x-x0),Math.abs(y-y0))>d(48))performSwipe(x-x0,y-y0,x0);
                    finish(true);return true;
                }
                held=null;
                if(refreshWaiting){refreshWaiting=false;handler.post(refresh);}
            }
            return super.dispatchTouchEvent(ev);
        }
    }

    void close(){if(sheet!=null){Dialog old=sheet;sheet=null;old.dismiss();}}
    LinearLayout sheet(String title){
        close();
        Dialog dlg=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        sheet=dlg;
        LinearLayout pane=line(true);pane.setBackground(box(bg,28));
        pane.setPadding(d(16),d(10),d(16),d(16));
        View grip=new View(this);grip.setBackground(box(muted,3));pane.addView(grip,d(32),d(4));
        space(pane,12);
        LinearLayout header=line(false);
        TextView heading=label(title,21,ink);heading.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView done=label(tr("تم","Done"),15,ink);done.setGravity(Gravity.CENTER);
        done.setBackground(box(key,17)); done.setOnClickListener(v->close());header.addView(done,d(68),d(44));
        pane.addView(header,-1,-2);space(pane,12);
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=line(true);scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        pane.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        dlg.setContentView(pane);
        Window win=dlg.getWindow();
        win.setGravity(Gravity.BOTTOM);win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        win.setDimAmount(.35f);
        dlg.setCanceledOnTouchOutside(true);
        dlg.setOnDismissListener(d->{
            if(sheet==dlg)sheet=null;
            if(sheet==null)board.animate().scaleX(1f).scaleY(1f).setDuration(200).start();
        });
        dlg.show();
        win.setLayout(Math.min(d(520),root.getWidth()),Math.max(1,Math.round(root.getHeight()*.72f)));
        board.animate().scaleX(.90f).scaleY(.90f).setDuration(220).start();
        return body;
    }
    LinearLayout row(LinearLayout l,int res,String title,String sub,Runnable onClick){
        LinearLayout r=line(false);r.setPadding(d(15),d(12),d(15),d(12));
        r.setMinimumHeight(d(58));r.setBackground(box(key,18));
        if(res!=0)r.addView(icon(res,ink),d(22),d(22));
        LinearLayout texts=line(true);texts.setPadding(d(12),0,d(10),0);
        texts.addView(label(title,16,ink),-1,-2);
        if(sub!=null){space(texts,2);texts.addView(label(sub,13,muted),-1,-2);}
        r.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
        if(onClick!=null){
            r.addView(icon(rtl()?R.drawable.ic_arrow_left:R.drawable.ic_arrow_right,muted),d(17),d(17));
            r.setOnClickListener(v->onClick.run());
            r.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x356e7782),null,box(Color.WHITE,18)));
        }
        l.addView(r,-1,-2);space(l,7);
        return r;
    }
    void section(LinearLayout l,String title){
        space(l,8);TextView t=label(title,14,muted);t.setPadding(d(6),0,0,d(8));l.addView(t,-1,-2);
    }
    String direction(int code){return code==UP?tr("سحب للأعلى","Swipe up"):code==LEFT?tr("سحب لليسار","Swipe left"):tr("سحب لليمين","Swipe right");}
    String downLabel(int mode){
        if(mode==0)return tr("بحث التطبيقات والويب","Apps and web search");
        return mode==1?tr("اليمين للإعدادات السريعة واليسار للإشعارات","Right for quick settings, left for notifications"):
                tr("اليمين للإشعارات واليسار للإعدادات السريعة","Right for notifications, left for quick settings");
    }
    void settings(){
        LinearLayout l=sheet(tr("إعدادات سول","Soul settings"));
        row(l,R.drawable.ic_shapes,tr("الودجات","Widgets"),tr("حسب التطبيق","Grouped by app"),this::widgets);
        row(l,R.drawable.ic_home_line,tr("الشاشة الرئيسية الافتراضية","Default home"),"Soul Launcher",()->{close();defaultHome(true);});
        row(l,R.drawable.ic_clock,tr("ترتيب حسب الاستخدام","Sort by usage"),
                tr("يرتّب الأيقونات المنفردة مرّة واحدة ويُبقي المجموعات","Reorder individual apps once, keeping folders"),()->{
            if(access()){close();reload(true);return;}
            LinearLayout help=sheet(tr("إحصائيات الاستخدام","Usage access"));
            section(help,tr("يستخدم سول مدة تشغيل التطبيقات خلال آخر ٢٨ يوماً على الجهاز فقط. تقدر تترك الإذن مغلق وتحتفظ بترتيبك.",
                "Soul uses the last 28 days of app use on this phone only. You can keep your layout without granting access."));
            row(help,R.drawable.ic_clock,tr("فتح صلاحية الاستخدام","Open usage access"),null,()->{
                close();try{startActivityForResult(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),USAGE);}
                catch(RuntimeException e){tell(tr("الخيار غير متاح","Usage settings unavailable"));}
            });
        });
        section(l,tr("الإيماءات • الصفحات أولاً","Gestures · pages first"));
        for(int action:new int[]{RIGHT,LEFT,UP}){
            Entry e=apps.get(prefs.getString("direction"+action,""));
            row(l,action==RIGHT?R.drawable.ic_arrow_right:action==LEFT?R.drawable.ic_arrow_left:R.drawable.ic_arrow_up,
                direction(action),e==null?tr("اختيار تطبيق","Choose app"):e.name,()->pick(action));
        }
        row(l,R.drawable.ic_arrow_down,tr("سحب للأسفل","Swipe down"),downLabel(prefs.getInt("down",0)),()->{
            LinearLayout options=sheet(tr("سحب للأسفل","Swipe down"));
            for(int n:new int[]{0,1,2})row(options,n==0?R.drawable.ic_search:R.drawable.ic_swap,downLabel(n),null,()->{
                prefs.edit().putInt("down",n).apply();if(n==0)settings();else panelSettings();
            });
        });
        section(l,tr("المظهر","Appearance"));
        row(l,R.drawable.ic_palette,tr("ألوان سول","Soul colors"),tr("النظام، أسود أو فضّي","System, Pure Black or Silver"),()->{
            LinearLayout styles=sheet(tr("ألوان سول","Soul colors"));
            for(String style:new String[]{"auto","black","silver"})
                row(styles,prefs.getString("theme","auto").equals(style)?R.drawable.ic_check:R.drawable.ic_palette,
                    style.equals("auto")?tr("النظام","System"):style.equals("black")?tr("أسود","Pure Black"):tr("فضّي","Silver"),null,()->{
                        prefs.edit().putString("theme",style).apply();palette();root.setBackgroundColor(bg);render(false);settings();
                    });
        });
        section(l,tr("اضغط مطوّلاً للتعديل، أو اسحب من الزاوية العلوية الخارجية لتغيير الحجم بعد الضغط المطوّل.",
                "Hold a tile to edit. Hold its top end corner and drag to resize."));
    }
    void panelSettings(){
        LinearLayout l=sheet(tr("فتح لوحات النظام","System panels"));
        section(l,getString(R.string.panel));
        row(l,R.drawable.ic_hand,tr("إعدادات تسهيل الاستخدام","Accessibility settings"),null,()->{close();openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS);});
        row(l,R.drawable.ic_search,tr("استخدام البحث بدلاً منها","Use search instead"),null,()->{prefs.edit().putInt("down",0).apply();close();});
    }
    void pick(int action){appList(action);}
    void search(){appList(SEARCH);}
    String norm(String s){
        return s.trim().toLowerCase(Locale.ROOT).replace('أ','ا').replace('إ','ا').replace('آ','ا').replace('ى','ي')
            .replaceAll("[\\u064B-\\u065F\\u0640]","");
    }
    void appList(int action){
        boolean search=action==SEARCH;
        LinearLayout box=sheet(search?tr("البحث","Search"):direction(action));
        EditText field=new EditText(this);field.setSingleLine();field.setTextColor(ink);field.setHintTextColor(muted);
        field.setHint(search?tr("تطبيق أو بحث على الويب","App or web search"):tr("اسم التطبيق","App name"));
        field.setBackground(box(key,18));field.setPadding(d(16),0,d(16),0);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.addView(field,-1,d(54));space(box,8);
        if(!search)row(box,R.drawable.ic_undo_2,tr("إلغاء التعيين","Unassign"),null,()->{prefs.edit().remove("direction"+action).apply();settings();});
        LinearLayout results=line(true);box.addView(results,-1,-2);
        ArrayList<Entry> matches=new ArrayList<>();
        Runnable update=()->{
            results.removeAllViews();matches.clear();String q=norm(field.getText().toString());
            for(Entry e:apps.values())if(norm(e.name).contains(q)||e.pkg.toLowerCase(Locale.ROOT).contains(q))matches.add(e);
            if(matches.isEmpty()&&search&&!q.isEmpty())row(results,R.drawable.ic_search,tr("البحث في المتصفح","Search the web"),field.getText().toString(),()->web(field.getText().toString()));
            for(Entry e:matches){
                LinearLayout r=row(results,0,e.name,null,()->{
                    if(search)launch(e.id);
                    else{prefs.edit().putString("direction"+action,e.id).apply();settings();}
                });
                ImageView im=new ImageView(this);im.setImageDrawable(image(e));r.addView(im,0,new LinearLayout.LayoutParams(d(32),d(32)));
            }
        };
        field.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable s){update.run();}
        });
        field.setOnEditorActionListener((v,id,ev)->{
            if(ev!=null && ev.getAction()!=KeyEvent.ACTION_DOWN)return true;
            String q=field.getText().toString().trim();if(q.isEmpty())return true;
            if(matches.isEmpty()){if(search)web(q);}
            else if(search)launch(matches.get(0).id);
            else {prefs.edit().putString("direction"+action,matches.get(0).id).apply();settings();}
            return true;
        });
        update.run();
        if(search){field.requestFocus();field.post(()->getSystemService(InputMethodManager.class).showSoftInput(field,InputMethodManager.SHOW_IMPLICIT));}
    }
    void web(String text){
        if(text.trim().isEmpty())return;
        Uri url=new Uri.Builder().scheme("https").authority("www.google.com").path("/search").appendQueryParameter("q",text.trim()).build();
        try{startActivity(new Intent(Intent.ACTION_VIEW,url).addCategory(Intent.CATEGORY_BROWSABLE));close();}
        catch(RuntimeException e){tell(tr("لم يتم العثور على متصفح","No browser available"));}
    }
    void folder(Tile group){
        LinearLayout l=sheet("");
        GridLayout grid=new GridLayout(this);grid.setColumnCount(3);l.addView(grid,-1,-2);
        int w=(Math.min(d(520),root.getWidth())-d(36))/3;
        for(String id:new ArrayList<>(group.apps)){
            View v=appView(new Tile(id),w,d(98));
            v.setOnLongClickListener(a->{
                group.apps.remove(id);items.add(items.indexOf(group)+1,new Tile(id));
                close();save();render(true);return true;
            });
            grid.addView(v,w,d(98));
        }
    }
    void options(Tile a){
        if(!items.contains(a))return;
        Entry e=a.apps.isEmpty()?null:apps.get(a.apps.get(0));
        LinearLayout l=sheet(a.widget()?tr("حجم الودجت","Widget size"):a.group()?"":e==null?"":e.name);
        TextView count=label(a.w+" × "+a.h,23,ink);count.setGravity(Gravity.CENTER);l.addView(count,-1,d(50));
        for(boolean horizontal:new boolean[]{true,false}){
            LinearLayout r=line(false);
            r.addView(label(horizontal?tr("العرض","Width"):tr("الارتفاع","Height"),16,ink),new LinearLayout.LayoutParams(0,-2,1));
            for(int sign:new int[]{-1,1}){
                TextView b=label(sign<0?"−":"+",23,ink);b.setGravity(Gravity.CENTER);b.setBackground(box(key,18));
                b.setOnClickListener(v->{resize(a,a.w+(horizontal?sign:0),a.h+(horizontal?0:sign));save();count.setText(a.w+" × "+a.h);});
                r.addView(b,d(64),d(48));r.addView(new Space(this),d(6),1);
            }
            l.addView(r,-1,d(60));
        }
        section(l,tr("للنقل اسحب بعد الضغط المطول. انتظر فوق منتصف الأيقونة للتجميع أو عند طرفها لإفساح مكان.",
                    "Hold and drag to move. Pause over the center to group or at the edge to insert."));
        if(a.widget())row(l,R.drawable.ic_undo_2,tr("إزالة الودجت","Remove widget"),null,()->{
            items.remove(a);hosts.remove(a.widget);release(a.widget);close();save();render(true);
        });
        row(l,R.drawable.ic_settings,tr("إعدادات سول","Soul settings"),null,this::settings);
    }

    int cells(int pixels,int cell){return Math.max(1,(pixels+d(10)+cell-1)/cell);}
    int span(AppWidgetProviderInfo info,boolean x){
        int target=0;
        if(Build.VERSION.SDK_INT>=31)target=x?info.targetCellWidth:info.targetCellHeight;
        if(target<=0)target=cells(x?info.minWidth:info.minHeight,x?cw:ch);
        return clamp(target,x?cols:rows);
    }
    int limit(AppWidgetProviderInfo p,boolean x,int proposed,int original){
        int grid=x?cols:rows, step=x?cw:ch;
        if((p.resizeMode & (x?AppWidgetProviderInfo.RESIZE_HORIZONTAL:AppWidgetProviderInfo.RESIZE_VERTICAL))==0)return original;
        int minPx=x?p.minResizeWidth:p.minResizeHeight;
        if(minPx<=0)minPx=x?p.minWidth:p.minHeight;
        int min=Math.min(span(p,x),clamp(cells(minPx,step),grid));
        int maxPx=Build.VERSION.SDK_INT>=31?(x?p.maxResizeWidth:p.maxResizeHeight):0;
        int max=maxPx<=0?grid:clamp((maxPx+d(10))/step,grid);
        return Math.max(min,Math.min(max,proposed));
    }
    void resize(Tile t,int w,int h){
        if(t.widget()){
            AppWidgetProviderInfo p=wm.getAppWidgetInfo(t.widget);if(p==null)return;
            w=limit(p,true,w,t.w);h=limit(p,false,h,t.h);
        }else{w=clamp(w,Math.min(3,cols));h=clamp(h,Math.min(3,rows));}
        if(w==t.w&&h==t.h)return;
        t.w=w;t.h=h;pack(items,cols,rows);page=t.page;
        render(true);
    }
    View widgetView(Tile t,int w,int h){
        FrameLayout frame=new FrameLayout(this);int m=d(5);
        AppWidgetProviderInfo p=wm.getAppWidgetInfo(t.widget);
        if(p!=null)try{
            AppWidgetHostView v=hosts.get(t.widget);
            if(v==null){v=host.createView(this,t.widget,p);hosts.put(t.widget,v);}
            if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);
            v.setBackground(box(Color.TRANSPARENT,23));
            v.setOutlineProvider(new ViewOutlineProvider(){
                public void getOutline(View view,Outline outline){
                    outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),d(23));outline.setAlpha(1f);
                }
            });
            v.setClipToOutline(true);
            int dw=Math.max(1,Math.round((w-2*m)/density)),dh=Math.max(1,Math.round((h-2*m)/density));
            if(Build.VERSION.SDK_INT>=31)v.updateAppWidgetSize(new Bundle(),Collections.singletonList(new android.util.SizeF(dw,dh)));
            else v.updateAppWidgetSize(new Bundle(),dw,dh,dw,dh);
            frame.addView(v,new FrameLayout.LayoutParams(Math.max(1,w-2*m),Math.max(1,h-2*m),Gravity.CENTER));
            return frame;
        }catch(RuntimeException ignored){}
        TextView fallback=label(tr("الودجت غير متاح","Widget unavailable"),14,ink);
        fallback.setBackground(box(key,22));fallback.setGravity(Gravity.CENTER);
        fallback.setOnClickListener(v->options(t));frame.addView(fallback,-1,-1);
        return frame;
    }
    void widgets(){
        LinearLayout body=sheet(tr("الودجات","Widgets"));
        TreeMap<String,ArrayList<AppWidgetProviderInfo>> groups=new TreeMap<>(Collator.getInstance());
        for(AppWidgetProviderInfo p:wm.getInstalledProviders()){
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
        LinearLayout list=sheet(name);
        row(list,R.drawable.ic_shapes,tr("كل التطبيقات","All apps"),null,this::widgets);
        for(AppWidgetProviderInfo p:examples){
            int a=span(p,true),b=span(p,false);
            String title=p.loadLabel(pm);
            LinearLayout card=line(true);card.setPadding(d(12),d(12),d(12),d(12));card.setBackground(box(key,22));
            card.addView(label(title+"  ·  "+a+" × "+b,16,ink),-1,-2);space(card,10);
            int width=Math.min(Math.min(d(460),root.getWidth()-d(60)),a*d(83));
            int height=Math.min(d(205),Math.max(d(68),b*d(74)));
            FrameLayout preview=new FrameLayout(this);preview.setBackground(box(bg,18));preview.setClipToOutline(true);
            View example=null;
            if(Build.VERSION.SDK_INT>=31&&p.previewLayout!=0)try{
                example=new RemoteViews(p.provider.getPackageName(),p.previewLayout).apply(this,preview);
            }catch(RuntimeException ignored){}
            if(example==null){
                ImageView im=new ImageView(this);im.setScaleType(ImageView.ScaleType.FIT_CENTER);
                im.setPadding(d(7),d(7),d(7),d(7));
                Drawable img=null;
                try{img=p.loadPreviewImage(this,0);}catch(RuntimeException ignored){}
                if(img==null){
                    try{img=p.loadIcon(this,0);}catch(RuntimeException ignored){}
                    im.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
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
        AppWidgetProviderInfo p=wm.getAppWidgetInfo(pending);
        if(p==null){abandon();return;}
        if(p.configure==null)putWidget();
        else try{host.startAppWidgetConfigureActivityForResult(this,pending,0,CONFIG,null);}
        catch(RuntimeException e){abandon();tell(tr("تعذّر فتح إعدادات الودجت","Widget setup unavailable"));}
    }
    void putWidget(){
        AppWidgetProviderInfo p=wm.getAppWidgetInfo(pending);
        if(p==null){abandon();return;}
        if(cw==0){if(!isFinishing()&&!isDestroyed())board.postDelayed(this::putWidget,40);return;}
        Tile t=new Tile();t.widget=pending;t.w=span(p,true);t.h=span(p,false);
        pending=-1;int index=0;
        while(index<items.size()&&items.get(index).page<page)index++;
        if(page==0)index=Math.min(items.size(),cols);
        items.add(index,t);pack(items,cols,rows);page=t.page;
        save();render(true);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==USAGE){if(access()){prefs.edit().putBoolean("sortWhenReady",true).apply();reload(true);}return;}
        if((request!=BIND&&request!=CONFIG)||pending<0)return;
        if(result!=RESULT_OK){abandon();return;}
        if(request==BIND)configureWidget();else putWidget();
    }
}

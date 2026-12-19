package soul.home;

import android.app.*;
import android.appwidget.AppWidgetProviderInfo;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static soul.home.Layout.*;

/** Runs in an isolated emulator. Does not change the device's default home or permissions. */
public final class HomeSmoke extends Instrumentation {
    private Home home;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private void ui(Runnable task){
        AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{
            try{task.run();}catch(Throwable failure){error.set(failure);}
        });
        if(error.get()!=null)throw new AssertionError(error.get());
        waitForIdleSync();
    }
    private void touch(int action,float x,float y){
        long now=SystemClock.uptimeMillis();
        MotionEvent event=MotionEvent.obtain(now,now,action,x,y,0);
        home.board.dispatchTouchEvent(event);event.recycle();
    }
    private void swipeLeft(){
        float w=home.board.getWidth(),y=home.board.getHeight()*.5f;
        touch(MotionEvent.ACTION_DOWN,w*.76f,y);
        touch(MotionEvent.ACTION_MOVE,w*.45f,y);
        check(home.board.offset()<0,"No direct swipe tracking");
        touch(MotionEvent.ACTION_UP,w*.18f,y);
    }
    private void swipeRight(){
        float w=home.board.getWidth(),y=home.board.getHeight()*.5f;
        touch(MotionEvent.ACTION_DOWN,w*.18f,y);
        touch(MotionEvent.ACTION_MOVE,w*.55f,y);
        touch(MotionEvent.ACTION_UP,w*.82f,y);
    }

    private void checkPaintedPage(int expected){
        Board board=home.board;
        check(home.page==expected && !board.busy() && board.offset()==0,
                "Page did not settle at "+expected+", page="+home.page+" offset="+board.offset());
        FrameLayout page=board.layers.get(expected);
        check(page.getLeft()==board.strip.getScrollX() && page.getWidth()==board.getWidth(),
                "The viewport and page bounds differ");
        // Paint into a transparent surface. A non-null ImageView or a clickable
        // accessibility node alone cannot establish that a single icon was drawn.
        Bitmap frame=Bitmap.createBitmap(board.getWidth(),board.getHeight(),Bitmap.Config.ARGB_8888);
        board.draw(new Canvas(frame));
        int count=0;
        for(Tile t:home.items)if(t.page==expected && !t.widget()){
            View v=home.views.get(t);
            int left=home.grid.left(t), top=home.grid.top(t);
            check(v!=null && v.getParent()==page && v.isShown() && hasIcon(v), "Lost icon at "+t.x+","+t.y);
            check(board.input.hit(left+home.grid.cw/2f,top+home.grid.ch/2f)==t,"Touch on a different page");
            boolean painted=false;
            for(int y=top;y<top+home.grid.ch&&!painted;y+=4)
                for(int x=left;x<left+home.grid.cw;x+=4)
                    if(Color.alpha(frame.getPixel(x,y))>16){painted=true;break;}
            if (!painted) {
                ImageView icon=findControl(v,ImageView.class);
                throw new AssertionError("Transparent icon on page "+expected+" at "+t.x+","+t.y
                        +" id="+t.apps+" expected "+left+","+top+" actual "+v.getX()+","+v.getY()
                        +" size="+v.getWidth()+"x"+v.getHeight()+" tile alpha="+v.getAlpha()
                        +" icon="+icon+" matrix="+icon.getImageMatrix()
                        +" drawable="+icon.getDrawable()+" bounds="+icon.getDrawable().getBounds()
                        +" visible="+icon.getDrawable().isVisible()+" page="+page+" strip="+board.strip);
            }
            count++;
        }
        frame.recycle();
        check(count>0,"Empty page "+expected);
    }

    private void exercisePager(SharedPreferences prefs){
        Map<Tile,View> originals=new HashMap<>(), images=new HashMap<>();
        ui(()->{
            check(home.pages>=4,"Not enough pages for three swipes");
            check(Artwork.render(new ColorDrawable(Color.TRANSPARENT),48)==null,"Cached invisible icon");
            check(Artwork.render(new ColorDrawable(Color.WHITE),48)!=null,"Discarded visible icon");
            checkPaintedPage(0);
            originals.putAll(home.views);
            for(Tile t:home.items) images.put(t, ((ViewGroup)home.views.get(t)).getChildAt(0));
        });
        for(int i=1;i<=3;i++){
            final int destination=i;
            ui(this::swipeLeft);
            SystemClock.sleep(500);
            ui(()->checkPaintedPage(destination));
        }
        for(int i=2;i>=0;i--){
            final int destination=i;
            ui(this::swipeRight);
            SystemClock.sleep(500);
            ui(()->checkPaintedPage(destination));
        }
        ui(()->{
            for(int n=0;n<3;n++){
                swipeLeft();
                check(home.board.settling(),"Transition did not start");
                home.board.pageAnimator.setCurrentFraction(.65f);
            }
            check(home.page==3,"Interrupted gestures lost a page");
            homeKey();
            checkPaintedPage(0);
            // Exercise a real catalog refresh as well. The emulator may install
            // additional apps asynchronously, so check every original view by identity.
            home.board.refreshApps(home.apps.keySet());
            home.render(false);
            for(Tile t:originals.keySet()){
                check(home.views.get(t)==originals.get(t),"Replaced an app view: "+t.apps);
                check(((ViewGroup)home.views.get(t)).getChildAt(0)==images.get(t),"Replaced an icon: "+t.apps);
            }
            checkPaintedPage(0);
            prefs.edit().putBoolean("mirror",true).apply();
            home.refreshGrid();
        });
        ui(()->{
            for(int n=1;n<=3;n++){
                swipeRight();
                home.board.pageAnimator.end();
                checkPaintedPage(n);
            }
            homeKey();
            checkPaintedPage(0);
            prefs.edit().putBoolean("mirror",false).apply();
            home.refreshGrid();
        });
    }

    private <T extends View> T findControl(View v, Class<T> kind) {
        if (kind.isInstance(v)) return kind.cast(v);
        if (v instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++) {
                T found=findControl(group.getChildAt(i),kind);
                if(found!=null)return found;
            }
        }
        return null;
    }

    private void capture(String screen) {
        SystemClock.sleep(325);
        ui(() -> {
            View v=home.ui.sheet.getWindow().getDecorView();
            check(v.getWidth()>0 && v.getHeight()>0,"Unmeasured settings");
            Bitmap image=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(image));
            try(java.io.FileOutputStream file=new java.io.FileOutputStream(
                    new java.io.File(home.getCacheDir(),screen+".png"))) {
                check(image.compress(Bitmap.CompressFormat.PNG,100,file),"Screen encoding");
            } catch(java.io.IOException failed) { throw new AssertionError(failed); }
            image.recycle();
        });
    }

    private void exerciseOptions(SharedPreferences prefs) {
        ui(() -> {
            home.settings.settings();
            check(home.ui.settingsScreen && findControl(home.ui.sheet.getWindow().getDecorView(),GridPreview.class)!=null,
                    "Missing preview");
        });
        capture("home-settings");
        ui(() -> home.settings.options.motion());
        capture("motion");
        ui(() -> {
            View v=home.ui.sheet.getWindow().getDecorView();
            check(containsText(v,home.tr("متوازنة","Balanced")),"Missing speed control");
            prefs.edit().putInt("motionSpeed",0).putBoolean("pressFeedback",true)
                    .putBoolean("rememberPage",true).putBoolean("mono",true).putInt("indicator",1).apply();
            home.ui.close();
            home.refreshGrid();
            check(home.motion.duration(200)==144,"Motion speed");
            home.board.jumpTo(1);
            home.returnToHome(false);
            check(home.page==1&&containsText(home.dots,"2 / "+home.pages),"Did not retain page and fraction");
            home.board.jumpTo(0);
            ImageView icon=findControl(home.views.get(home.items.get(0)),ImageView.class);
            check(icon!=null && icon.getColorFilter()!=null,"Grayscale not applied");
            prefs.edit().putInt("frame",2).apply();
            home.refreshGrid();
            check(icon.getPaddingLeft()>0 && icon.getBackground()!=null,"Framed icon lost inset");
            prefs.edit().remove("frame").remove("motionSpeed").remove("pressFeedback").remove("rememberPage")
                    .remove("mono").remove("indicator").apply();
            home.refreshGrid();
            check(icon.getColorFilter()==null && icon.getPaddingLeft()==0 && icon.getBackground()==null,"Icon effects were not cleared");
            home.settings.options.surfaces();
        });
        capture("details");
        ui(() -> {
            home.settings.options.search();
            home.settings.options.taps();
            home.settings.saved();
            home.settings.gridMenu();
            check(home.settings.updateSample!=null,"Grid preview detached");
            home.settings.appearance();
            check(home.settings.updateSample==null,"Stale grid preview");
            home.ui.close();
            AppEntry probe=home.apps.values().stream().filter(a->a.pkg.equals(getContext().getPackageName()))
                    .findFirst().get();
            prefs.edit().putBoolean("autoKeyboard",false).putBoolean("webSearch",false)
                    .putString("alias:"+probe.id,"إختِبـار واحد").putBoolean("favorite:"+probe.id,true).apply();
            home.picker.search();
            View root=home.ui.sheet.getWindow().getDecorView();
            ListView list=findControl(root,ListView.class);
            EditText input=findControl(root,EditText.class);
            check(list.getItemAtPosition(0)==probe,"Favorite not first");
            input.setText("اختبار واحد");
            check(list.getCount()==1&&list.getItemAtPosition(0)==probe,"Arabic alias");
            input.setText("xxxx_no_app_xxxx");
            check(list.getCount()==0,"Web fallback ignored local-only option");
            home.ui.close();
            prefs.edit().remove("autoKeyboard").remove("webSearch").remove("alias:"+probe.id)
                    .remove("favorite:"+probe.id).apply();
            home.ar=true;
            home.settings.settings();
            home.ui.sheet.getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        });
        capture("settings-ar");
        ui(() -> {
            home.ui.close();
            home.ar=Locale.getDefault().getLanguage().equals("ar");
            home.board.jumpTo(home.pages-1);
            prefs.edit().putInt("doubleTap",SETTINGS).apply();
            float x=home.board.getWidth()*.5f, y=home.grid.startTop+home.grid.ch/2f;
            check(home.board.input.hit(x,y)==null,"Expected a gap for double tap");
            touch(MotionEvent.ACTION_DOWN,x,y);touch(MotionEvent.ACTION_UP,x,y);
        });
        SystemClock.sleep(55);
        ui(() -> {
            float x=home.board.getWidth()*.5f, y=home.grid.startTop+home.grid.ch/2f;
            touch(MotionEvent.ACTION_DOWN,x,y);touch(MotionEvent.ACTION_UP,x,y);
            check(home.ui.settingsScreen,"Empty-space double tap did not open settings");
            prefs.edit().remove("doubleTap").apply();
            homeKey();
            home.widgets.widgets();
            home.settings.options.motion();
        });
        SystemClock.sleep(380);
        ui(() -> {
            check(home.settings.current==SettingsUi.Page.MOTION &&
                    containsText(home.ui.sheet.getWindow().getDecorView(),home.tr("متوازنة","Balanced")),
                    "Late widget response replaced a new panel");
            homeKey();
        });
    }

    private void exerciseLaunchChanges(SharedPreferences prefs) {
        AppEntry real = home.apps.values().stream().filter(e -> e.pkg.equals(getContext().getPackageName()))
                .findFirst().orElseThrow(() -> new AssertionError("Alias app missing"));
        long serial = Long.parseLong(real.id.substring(0,real.id.indexOf('|')));
        AppEntry disabled = new AppEntry(null, serial,
                new ComponentName(real.pkg, "soul.home.ProbeAlternate"), real.user, "Previous label");
        AppEntry resolved = home.catalog.resolver.resolve(disabled,Collections.singleton(disabled.id));
        check(resolved != null && real.id.equals(resolved.id),"Failed to resolve disabled icon before a scan");
        ui(() -> {
            Tile app = home.items.stream().filter(t -> t.apps.contains(real.id)).findFirst().get();
            View view = home.views.get(app);
            int x=app.x, y=app.y;
            String oldLayout = prefs.getString("savedLayout",null), undo = prefs.getString("tilesUndo",null);
            AppCatalog.Scan result = new AppCatalog.Scan();
            result.found.putAll(home.apps);
            result.removed.add(disabled.id);
            home.apps.remove(real.id);
            home.apps.put(disabled.id,disabled);
            app.apps.set(0,disabled.id);
            String snapshot=WorkspaceCodec.encode(home.items);
            prefs.edit().putString("direction"+UP,disabled.id).putString("alias:"+disabled.id,"رسائل")
                    .putBoolean("favorite:"+disabled.id,true).putString("tilesUndo",snapshot)
                    .putString("savedLayout",snapshot).apply();
            home.catalog.finishScan(home.catalog.epoch,result,Collections.singleton(real.pkg),false);
            check(app.apps.get(0).equals(real.id) && home.views.get(app)==view && app.x==x && app.y==y,
                    "Replacing alias changed slot or view");
            check(!home.apps.containsKey(disabled.id)&&home.apps.containsKey(real.id),"Old alias retained");
            check(real.id.equals(prefs.getString("direction"+UP,"")) && prefs.getBoolean("favorite:"+real.id,false)
                    && "رسائل".equals(prefs.getString("alias:"+real.id,"")),"Shortcut, favorite or alias lost");
            for(String key:new String[]{"tiles","savedLayout","tilesUndo"}) {
                Set<String> stored=WorkspaceCodec.inventory(WorkspaceCodec.decode(prefs.getString(key,null)));
                check(stored.contains(real.id)&&!stored.contains(disabled.id),"Saved alias in "+key);
            }
            AppCatalog.Scan label=new AppCatalog.Scan();
            label.found.putAll(home.apps);
            label.found.put(real.id,new AppEntry(real.info,serial,real.component,real.user,"New name"));
            home.catalog.finishScan(home.catalog.epoch,label,Collections.emptySet(),false);
            check("New name".contentEquals(view.getContentDescription()) && home.apps.get(real.id).search.equals("new name"),
                    "In-place name change did not rebind label or search");
            label.found.put(real.id,real);
            home.catalog.finishScan(home.catalog.epoch,label,Collections.emptySet(),false);
            prefs.edit().remove("direction"+UP).remove("favorite:"+real.id).remove("alias:"+real.id)
                    .putString("savedLayout",oldLayout).putString("tilesUndo",undo).apply();
        });
    }

    private void exerciseSingleHome() {
        ui(() -> {
            Board b = home.board;
            FrameLayout page = b.layers.get(0);
            b.strip.scrollTo(b.getWidth()*home.pages,0);
            page.scrollTo(0,b.getHeight());
            page.getChildAt(0).offsetLeftAndRight(b.getWidth());
            check(b.offset()!=0,"Missing offset fixture");
            home.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
            checkPaintedPage(0);
            check(b.layers.get(0)==page,"A changed offset rebuilt the active page");
            b.strip.removeView(page);
            page.setAlpha(0);
            home.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
            check(page.getParent()==b.strip && page.getAlpha()==1f,"One HOME left the page detached");
        });
        ui(() -> {
            checkPaintedPage(0);
            Board b=home.board;
            b.jumpTo(1);
            FrameLayout layer=b.layers.get(1);
            View child=layer.getChildAt(0);
            layer.removeView(child);
            b.strip.scrollTo(0,0);
            home.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
            check(home.page==1 && child.getParent()==layer && b.offset()==0,"Single HOME lost the selected page");
        });
        ui(() -> {
            checkPaintedPage(1);
            homeKey();
        });
    }

    private void checkFolder(){
        Dialog folder=home.ui.sheet;
        check(folder!=null && folder.isShowing(),"Missing folder");
        ViewGroup content=folder.findViewById(android.R.id.content);
        check(content.getChildCount()==1 && content.getChildAt(0) instanceof FrameLayout,"Unexpected folder controls");
        FrameLayout outside=(FrameLayout)content.getChildAt(0);
        check(outside.getChildCount()==1 && outside.getChildAt(0) instanceof ScrollView,"Unexpected folder header");
        ViewGroup apps=(ViewGroup)((ScrollView)outside.getChildAt(0)).getChildAt(0);
        check(apps instanceof GridLayout && apps.getChildCount()==2,"Non-app controls inside folder");
        for(int i=0;i<apps.getChildCount();i++)check(hasIcon(apps.getChildAt(i)),"Missing folder icon");
    }

    private void beginMove(Tile tile){
        float x=home.grid.left(tile)+home.grid.width(tile)*.5f;
        float y=home.grid.top(tile)+home.grid.height(tile)*.5f;
        touch(MotionEvent.ACTION_DOWN,x,y);
        home.handler.removeCallbacks(home.board.input.hold);
        home.board.input.hold.run();
    }
    private boolean containsText(View v, String text) {
        if(v instanceof TextView && text.contentEquals(((TextView)v).getText()))return true;
        if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++) if(containsText(g.getChildAt(i),text))return true;
        }
        return false;
    }

    private void checkHoldTimeout() {
        float[] finger=new float[2];
        ui(()->{
            Tile tile=home.items.get(0);
            finger[0]=home.grid.left(tile)+home.grid.cw*.5f;
            finger[1]=home.grid.top(tile)+home.grid.ch*.5f;
            touch(MotionEvent.ACTION_DOWN,finger[0],finger[1]);
            check(home.ui.sheet==null,"Menu on touch-down");
        });
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout()+250);
        ui(()->{
            check(home.ui.sheet!=null&&home.ui.sheet.isShowing(),"Hold timeout needs release");
            check(home.ui.sheet.getWindow().getDecorView().isShown(),"Invisible held menu");
            touch(MotionEvent.ACTION_CANCEL,finger[0],finger[1]);
            check(home.ui.sheet==null&&!home.board.busy(),"Cancel left a menu");
        });
    }

    private void checkLogo() {
        Bitmap logo=Artwork.render(home.getDrawable(R.drawable.soul_mark),360);
        check(logo!=null && Color.alpha(logo.getPixel(3,3))==0 &&
              Color.alpha(logo.getPixel(356,356))==0,"Square or invisible launcher icon");
        for(int y:new int[]{94,180,266}) {
            int first=-1, last=-1, runs=0;
            boolean prev=false;
            for(int x=0;x<360;x++){
                int pixel=logo.getPixel(x,y);
                boolean white=Color.alpha(pixel)>225 && Color.red(pixel)>165;
                if(white) {
                    if(!prev)runs++;
                    if(first<0)first=x;
                    last=x;
                }
                prev=white;
            }
            check(runs==3&&first>=58&&first<=62&&Math.abs(359-last-first)<=2,"Wrong logo scale or gutter");
        }
        logo.recycle();
    }

    private void checkPageRemoval() {
        List<Tile> saved = new ArrayList<>(home.items);
        home.items.clear();
        for(int i=0;i<3;i++) {
            Tile t=new Tile("0|synthetic/.Activity"+i);
            t.cell=new GridPlacement.Cell(i,i,1);
            home.items.add(t);
        }
        home.page=2;
        home.render(false);
        check(home.pages==3 && home.board.layers.size()==3,"Page fixture");
        home.items.remove(1);
        home.render(false);
        check(home.pages==2 && home.page==1 && home.board.strip.getChildCount()==2,"Empty middle page retained");
        home.items.remove(0);
        home.render(false);
        check(home.pages==1&&home.page==0&&home.board.strip.getChildCount()==1&&home.dots.getChildCount()==0,
                "Page or marker retained after removal");
        home.items.add(new Tile("0|synthetic/.NewInstall"));
        home.render(false);
        check(home.pages==1 && home.board.offset()==0,"Install restored an empty page");
        home.items.clear();
        home.items.addAll(saved);
        home.render(false);
    }

    private void checkActions() {
        String before=WorkspaceCodec.encode(home.items);
        AppEntry probe=home.apps.values().stream().filter(e->e.pkg.equals(getContext().getPackageName()))
                .findFirst().orElseThrow(()->new AssertionError("Menu test fixture missing"));
        Tile app=home.items.stream().filter(t->t.apps.contains(probe.id)).findFirst().get();
        check(app.page==0,"Probe expected on the first page");
        beginMove(app);
        Dialog heldMenu=home.ui.sheet;
        check(heldMenu!=null && heldMenu.isShowing(),"No menu during hold");
        check((heldMenu.getWindow().getAttributes().flags & HomeUi.HOLD_FLAGS)==HomeUi.HOLD_FLAGS,
                "Menu intercepted the pointer");
        touch(MotionEvent.ACTION_UP,home.grid.left(app)+home.grid.cw/2f,home.grid.top(app)+home.grid.ch/2f);
        check(home.ui.sheet==heldMenu && (heldMenu.getWindow().getAttributes().flags & HomeUi.HOLD_FLAGS)==0,
                "Menu was replaced or remained inert on release");
        View root=home.ui.sheet.getWindow().getDecorView();
        check(containsText(root,home.tr("معلومات التطبيق","App info")),"Missing info");
        check(containsText(root,home.tr("إلغاء التثبيت","Uninstall")),"Missing uninstall");
        home.ui.close();
        AppEntry self=home.apps.values().stream().filter(e->e.pkg.equals(home.getPackageName())).findFirst().get();
        check(!home.actions.apps.removable(self),"Launcher offered to remove itself");
        Intent request=AppActions.uninstallPrompt(probe.pkg);
        check(Intent.ACTION_DELETE.equals(request.getAction())&&("package:"+probe.pkg).equals(request.getDataString()),
                "Wrong removal request");
        home.actions.apps.fromSearch(probe);
        check(containsText(home.ui.sheet.getWindow().getDecorView(),home.tr("إظهار على الشاشة الرئيسية","Show on home screen")),
                "Search has no reveal action");
        home.actions.apps.reveal(probe.id);
        check(home.ui.sheet==null&&home.page==app.page,"Search did not navigate to app");
        check(before.equals(WorkspaceCodec.encode(home.items)),"Menu changed layout");
    }

    private void checkFolderDwell() {
        Tile source=home.items.get(0), target=home.items.get(2);
        float x=home.grid.left(target)+home.grid.cw*.5f, y=home.grid.top(target)+home.grid.ch*.5f;
        String snapshot=WorkspaceCodec.encode(home.items);
        home.store.save();
        beginMove(source);
        touch(MotionEvent.ACTION_MOVE,x,y);
        check(home.board.input.combine==null,"Center merged without a pause");
        home.board.input.over.run();
        check(home.board.input.combine==target&&!target.group(),"Dwell must only arm a folder");
        touch(MotionEvent.ACTION_UP,x,y);
        check(target.group()&&!home.items.contains(source),"Folder not committed");
        home.store.undo();
        check(snapshot.equals(WorkspaceCodec.encode(home.items)),"Dwell undo lost layout");
    }

    private void exerciseMoves(SharedPreferences prefs){
        Tile source=home.items.get(0),target=home.items.get(2);
        String baseline=WorkspaceCodec.encode(home.items);
        home.store.save();
        float x=home.grid.left(target)+home.grid.width(target)*(home.rtl()?.12f:.88f);
        float y=home.grid.top(target)+home.grid.height(target)*.5f;
        beginMove(source);
        check(home.ui.sheet!=null && home.board.input.dragging&&home.ghost.getVisibility()==View.GONE,"Menu allocated drag preview");
        touch(MotionEvent.ACTION_MOVE,x,y);
        check(home.ui.sheet==null && home.ghost.getVisibility()==View.VISIBLE,"Moving a held app did not replace the menu");
        home.board.input.over.run();
        check(home.items.get(0)==source&&baseline.equals(WorkspaceCodec.encode(home.items)),
                "Preview changed stored coordinates");
        check(home.board.input.vacant==2&&home.board.input.hit(x,y)==target,
                "Preview changed hit map or missing insertion outline");
        touch(MotionEvent.ACTION_CANCEL,x,y);
        check(home.items.get(0)==source&&home.views.get(source).isShown(),"Cancelled drag left hidden tile");
        check(baseline.equals(WorkspaceCodec.encode(home.items)),"Cancel changed layout");
        beginMove(source);
        touch(MotionEvent.ACTION_MOVE,x,y);
        touch(MotionEvent.ACTION_UP,x,y);
        check(home.items.indexOf(source)==2&&home.store.canUndo(),"Fast release lost move");
        home.store.undo();
        check(baseline.equals(WorkspaceCodec.encode(home.items))&&!home.store.canUndo(),"Undo failed");
        prefs.edit().putBoolean("lockDrag",true).apply();home.grid.dimensions();
        beginMove(home.items.get(0));
        check(!home.board.input.dragging,"Drag lock ignored");
        touch(MotionEvent.ACTION_CANCEL,x,y);
        prefs.edit().putBoolean("lockDrag",false).putBoolean("reduceMotion",true).apply();home.grid.dimensions();
        home.board.settle(1);
        check(!home.board.settling()&&home.page==1,"Reduce motion still running animator");
        homeKey();
        prefs.edit().putBoolean("reduceMotion",false).apply();home.grid.dimensions();
    }
    private void exerciseFreeDrop(boolean acrossPages) {
        GridMetrics grid = home.grid;
        int destination = home.pages - 1;
        int capacity = grid.rows * grid.cols;
        Tile held = home.items.get(acrossPages ? (destination - 1) * capacity : home.items.size() - 1);
        String id = held.apps.get(0);
        float fromX = grid.left(held) + grid.cw / 2f;
        float fromY = grid.top(held) + grid.ch / 2f;
        float x = grid.gridLeft + (grid.cols - .5f) * grid.cw;
        if (home.rtl()) x = home.board.getWidth() - x;
        float y = grid.startTop + grid.ch / 2f;
        String before = WorkspaceCodec.encode(home.items);
        home.store.save();
        beginMove(held);
        check(home.board.input.dragging, "Free-cell drag did not start");
        if (acrossPages) {
            touch(MotionEvent.ACTION_MOVE, home.board.getWidth() - 1f, fromY);
            home.board.input.flip.run();
            check(home.page == destination, "Did not enter the destination page");
        } else {
            touch(MotionEvent.ACTION_MOVE, x, y);
            check(home.board.input.vacant == capacity - 1, "Preview did not mark the requested corner");
        }
        touch(MotionEvent.ACTION_UP, x, y);
        check(home.page == destination && home.board.input.hit(x, y) == held,
                "Free drop landed in the wrong cell");
        check(home.board.input.vacant == -1 && !home.board.busy(), "Drop overlay did not clear");
        if (!acrossPages) check(home.board.input.hit(fromX, fromY) == null, "Source cell still occupied");
        home.items.clear();
        home.store.restore();
        home.render(false);
        Tile restored = home.board.input.hit(x, y);
        check(restored != null && restored.apps.contains(id), "Free drop did not survive reload");
        home.store.undo();
        check(before.equals(WorkspaceCodec.encode(home.items)) && home.board.input.hit(x, y) == null,
                "Undo did not restore the empty cell");
    }

    private boolean hasIcon(View view){
        if(view instanceof ImageView)return ((ImageView)view).getDrawable()!=null;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)if(hasIcon(group.getChildAt(i)))return true;
        }
        return false;
    }
    private void seedResizeInfo(Tile tile) {
        AppWidgetProviderInfo info = new AppWidgetProviderInfo();
        info.resizeMode = AppWidgetProviderInfo.RESIZE_BOTH;
        try {
            var id = WidgetController.class.getDeclaredField("resizingId");
            var provider = WidgetController.class.getDeclaredField("resizeProvider");
            id.setAccessible(true);
            provider.setAccessible(true);
            id.setInt(home.widgets, tile.widget);
            provider.set(home.widgets, info);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot configure the test widget", failure);
        }
    }
    private void checkHome(){
        FrameLayout current=home.board.layers.get(0);
        check(home.page==0&&current!=null&&current.isShown()&&current.getChildCount()>0,"No current home");
        check(current.getTranslationX()==0f&&current.getAlpha()==1f&&!home.board.busy(),"Home stuck off-screen");
        check(home.desk.getScaleX()==1f&&home.desk.getScaleY()==1f,"Home still scaled");
        int count=0;
        for(Tile t:home.items)if(home.here(t)&&!t.widget()){
            View v=home.views.get(t);
            check(v!=null&&v.isShown()&&v.getAlpha()==1f&&hasIcon(v),"Empty app view on HOME");
            count++;
        }
        check(count>0,"Home without icons");
    }
    private void homeKey(){
        home.returnToHome(false); // simulate HOME from an external foreground activity
        checkHome();
    }
    private void checkTile(ViewGroup tile){
        View strip=tile.getChildAt(0);
        TextView label=(TextView)tile.getChildAt(2);
        for(View v:new View[]{strip,label}){
            check(v.getWidth()>0&&v.getHeight()>0,"Empty theme sample");
            check(v.getLeft()>=0&&v.getRight()<=tile.getWidth()&&v.getTop()>=0&&v.getBottom()<=tile.getHeight(),"Theme overflow");
            check(Math.abs(v.getLeft()+v.getRight()-tile.getWidth())<=1,"Off-center theme");
        }
        check(Math.abs(strip.getTop()+label.getBottom()-tile.getHeight())<=1,"Vertical theme position");
        check((label.getGravity()&Gravity.HORIZONTAL_GRAVITY_MASK)==Gravity.CENTER_HORIZONTAL,"Theme caption gravity");
    }
    private int checkThemes(View view){
        if(view instanceof LinearLayout&&view.getContentDescription()!=null
                &&((LinearLayout)view).getChildCount()==3&&((LinearLayout)view).getChildAt(1) instanceof Space){
            checkTile((ViewGroup)view);return 1;
        }
        int n=0;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)n+=checkThemes(group.getChildAt(i));
        }
        return n;
    }
    private boolean cold;
    private final Map<ImageView, Object> firstImages = new IdentityHashMap<>();
    private final AtomicReference<Throwable> drawError = new AtomicReference<>();
    private int draws;
    private int firstHits;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        cold = args != null && "true".equals(args.getString("cold"));
        start();
    }

    private void inspectImages(View v, boolean initial) {
        if (v instanceof ImageView) {
            ImageView image = (ImageView) v;
            Object tag = image.getTag();
            if (tag == home.artwork || tag == null) return; // Soul vector or a paused profile
            check(tag instanceof IconStore.Icon, "Placeholder on draw " + draws + " for " + tag);
            check(image.getWidth() > 0 && image.getHeight() > 0 && image.isShown(), "Unmeasured icon");
            IconStore.Icon icon = (IconStore.Icon) tag;
            check(image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable
                    && ((android.graphics.drawable.BitmapDrawable)image.getDrawable()).getBitmap() == icon.pixels,
                    "Image does not contain its saved pixels");
            if (initial) firstImages.put(image, tag);
            else check(firstImages.get(image) == tag, "Unchanged icon replaced during refresh: " + icon.id);
        } else if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int n=0; n<group.getChildCount(); n++) inspectImages(group.getChildAt(n), initial);
        }
    }

    @Override public void callActivityOnCreate(Activity activity, Bundle state) {
        super.callActivityOnCreate(activity, state);
        if (!cold || !(activity instanceof Home)) return;
        home = (Home) activity;
        home.root.getViewTreeObserver().addOnDrawListener(() -> {
            if (drawError.get() != null || home.isFinishing()) return;
            try {
                draws++;
                check(home.board.visiblePageReady() && home.board.offset() == 0, "Invalid page on draw " + draws);
                if (draws == 1) firstHits = home.artwork.restoredImages;
                for (Tile tile : home.items) if (home.here(tile) && !tile.widget())
                    inspectImages(home.views.get(tile), draws == 1);
                check(!firstImages.isEmpty(), "No actual icons on the first frame");
                for (ImageView image : firstImages.keySet())
                    check(image.isShown() && image.getTag() == firstImages.get(image), "An icon disappeared");
            } catch (Throwable failure) {
                drawError.compareAndSet(null, failure);
            }
        });
    }

    private void coldRestore(Bundle result) throws Exception {
        check(IconStore.memory.size() == 0, "Expected a new process");
        Intent open = new Intent(getTargetContext(), Home.class).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        home = (Home) startActivitySync(open);
        for (int n=0; n<80; n++) {
            waitForIdleSync();
            if (draws > 0 && home.catalog.loaded) break;
            SystemClock.sleep(100);
        }
        ui(() -> {
            check(home.catalog.loaded, "Missing catalog after restore");
            check(firstHits > 0, "No icons read from persistent cache before first draw");
            checkPaintedPage(0);
            IconStore.memory.evictAll(); // attached icons must survive a complete LRU eviction
            // Force a real package revalidation without changing its image.
            for (AppEntry e : home.apps.values())
                if (e.pkg.equals(getContext().getPackageName())) home.artwork.invalidate(e.id);
            home.render(false);
        });
        for (int n=0; n<6; n++) {
            ui(() -> {
                home.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
                home.board.invalidate();
            });
            SystemClock.sleep(65);
        }
        if (drawError.get() != null) throw new AssertionError(drawError.get());
        ui(() -> {
            check(draws > 1, "No redrawn frames observed");
            checkHome();
            checkPaintedPage(0);
            home.finish();
        });
        result.putString("stream","SOUL_COLD_OK firstFrameDiskHits=" + firstHits
                + " stableIcons=" + firstImages.size() + " draws=" + draws + "\n");
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            if (cold) {
                coldRestore(result);
                finish(Activity.RESULT_OK,result);
                return;
            }
            Context ctx=getTargetContext();
            SharedPreferences prefs=ctx.getSharedPreferences("soul.home.v2",Context.MODE_PRIVATE);
            prefs.edit().putBoolean("homePrompt",true).putInt("cols",6).putInt("rows",10).commit();
            Intent open=new Intent(ctx,Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            home=(Home)startActivitySync(open);
            for(int n=0;n<60;n++){
                waitForIdleSync();
                if(home.catalog.loaded&&home.board.getWidth()>0)break;
                SystemClock.sleep(150);
            }
            exerciseLaunchChanges(prefs);
            ui(()->{
                check(home.catalog.loaded&&!home.apps.isEmpty(),"Launchable apps missing");
                check(home.grid.cols==6&&home.grid.rows==10&&!home.grid.labels,"Grid / labels");
                check(home.getRequestedOrientation()==android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                        "Home must request portrait");
                check(home.apps.values().stream().anyMatch(e->e.pkg.equals(home.getPackageName())),
                        "Soul settings icon missing");
                Set<String> present=new HashSet<>();
                for(Tile t:home.items)present.addAll(t.apps);
                check(present.containsAll(home.apps.keySet()),"Installed apps omitted");
                check(home.getPackageManager().checkPermission("android.permission.INTERNET",home.getPackageName())
                        ==android.content.pm.PackageManager.PERMISSION_DENIED,"Internet permission present");
                // Keep distinct, inactive-profile tiles across real package-change callbacks.
                // Duplicating a live activity is invalid and reconcile removes it on reload.
                while(home.items.size()<188){
                    home.items.add(new Tile("-9|sample.test/.App"+home.items.size()));
                }
                home.render(false);
            });
            exercisePager(prefs);
            exerciseOptions(prefs);
            exerciseSingleHome();
            ui(()->{
                check(home.pages>=2,"Overflow pages");
                swipeLeft();
                check(home.page==1,"Release failed: "+home.page+"/"+home.pages+" sheet="+(home.ui.sheet!=null));
                var animation = home.board.pageAnimator;
                check(animation != null, "Expected the page to be settling");
                float position = home.board.offset();
                home.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
                check(home.board.pageAnimator == animation && home.board.offset() == position,
                        "HOME interrupted an in-progress page animation");
                float x = home.board.getWidth() / 2f, y = home.board.getHeight() / 2f;
                touch(MotionEvent.ACTION_DOWN, x, y);
                check(home.board.offset() == position, "Repeating a swipe snapped the page");
                touch(MotionEvent.ACTION_UP, x, y);
            });
            SystemClock.sleep(480);
            ui(()->{
                check(home.page==1,"After settle: "+home.page+"/"+home.pages+" items="+home.items.size());
                FrameLayout visible=home.board.layers.get(1);
                View first=visible.getChildAt(0);
                int position=home.board.strip.getScrollX();
                for(int press=0;press<3;press++)
                    home.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
                check(home.page==1&&home.board.layers.get(1)==visible&&visible.getChildAt(0)==first
                        &&home.board.strip.getScrollX()==position&&!home.board.settling(),"Repeated HOME redrew or moved page");
                home.page=home.pages-1;home.render(false);
                swipeLeft();
                check(home.ui.sheet==null,"Unassigned left swipe opened a picker");
                homeKey();
                home.performSwipe(home.board.getWidth()*.5f,0,0);
                check(home.ui.sheet==null,"Unassigned right swipe opened a picker");
                home.performSwipe(0,-home.d(150),0);
                check(home.ui.sheet==null,"Unassigned up swipe opened a picker");
                prefs.edit().putInt("down",DOWN_NONE).apply();
                home.performSwipe(0,home.d(150),0);
                check(home.ui.sheet==null,"Disabled swipe triggered an action");
                prefs.edit().putInt("down",DOWN_TOOLS).apply();
                if(!Panels.connected()){
                    home.performSwipe(0,home.d(150),0);
                    check(home.ui.sheet==null,"Down swipe opened settings");
                }
                prefs.edit().putInt("down",DOWN_SEARCH).apply();
                for(int n=0;n<4;n++){swipeLeft();homeKey();}
                float w=home.board.getWidth(),y=home.board.getHeight()*.5f;
                touch(MotionEvent.ACTION_DOWN,w*.8f,y);touch(MotionEvent.ACTION_MOVE,w*.22f,y);
                homeKey();
            });
            SystemClock.sleep(300);
            ui(()->{
                checkHome();
                // A structural reflow can reattach a page without replacing its app views.
                FrameLayout existing=home.board.layers.get(0);
                home.board.strip.removeView(existing);
                home.reflow(false,false);
                check(home.board.layers.get(0)==existing && existing.getParent()==home.board.strip,"Page reattach");
                checkHome();
                FrameLayout visible=home.board.layers.get(0);
                int n=home.items.size();
                home.catalog.loading=true;
                home.catalog.finishScan(home.catalog.epoch,new AppCatalog.Scan(),Collections.emptySet(),false);
                check(!home.catalog.loading&&home.items.size()==n&&home.board.layers.get(0)==visible,"Empty scan replaced live page");
                home.handler.removeCallbacks(home.catalog.refresh);
                AppCatalog.Scan same=new AppCatalog.Scan();same.found.putAll(home.apps);
                home.catalog.dirty=false;
                home.catalog.finishScan(home.catalog.epoch,same,Collections.emptySet(),false);
                check(home.board.layers.get(0)==visible,"Unchanged scan tore down icons");
                home.catalog.finishScan(home.catalog.epoch,same,Collections.singleton(home.apps.values().iterator().next().pkg),false);
                checkHome();
                home.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(new ComponentName(home.getPackageName(),"soul.home.SettingsEntry")));
            });
            SystemClock.sleep(300);
            ui(()->{
                check(home.ui.sheet!=null&&home.ui.sheet.isShowing()&&home.ui.settingsScreen,"App icon did not open settings");
                check(home.ui.sheet.getWindow().getAttributes().height==ViewGroup.LayoutParams.MATCH_PARENT,
                        "Settings did not fill the screen");
                check(home.desk.getScaleX()==1f&&home.desk.getScaleY()==1f,"Desktop scaled behind settings");
                homeKey();check(home.ui.sheet==null,"HOME did not close settings");
                home.settings.settings();
                Dialog settings=home.ui.sheet;
                home.settings.gridMenu();
                check(settings==home.ui.sheet&&home.settings.current==SettingsUi.Page.GRID,"Replaced settings window");
                check(home.ui.settingsScreen,"Grid settings opened a sheet");
            });
            ui(()->home.settings.appearance());
            SystemClock.sleep(300);
            ui(()->{
                check(checkThemes(home.ui.sheet.getWindow().getDecorView())==6,"Expected six theme cards");
                for(int dir:new int[]{View.LAYOUT_DIRECTION_LTR,View.LAYOUT_DIRECTION_RTL}){
                    LinearLayout tile=home.settings.themeTile(4,"أسود وذهبي");
                    tile.setLayoutDirection(dir);
                    tile.measure(View.MeasureSpec.makeMeasureSpec(home.d(90),View.MeasureSpec.EXACTLY),
                                 View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                    tile.layout(0,0,tile.getMeasuredWidth(),tile.getMeasuredHeight());
                    checkTile(tile);
                }
                homeKey();
            });
            ui(()->{checkHome();home.settings.gestures();});
            ui(()->home.settings.downMenu());
            ui(()->{
                check(home.ui.sheet.isShowing()&&home.ui.settingsScreen,"Full-screen down options missing");
                home.ui.close();home.performSwipe(0,home.d(150),0);
            });
            ui(()->{check(home.ui.sheet.isShowing()&&!home.ui.settingsScreen,"Search missing or opened settings");home.ui.close();});
            ui(this::checkLogo);
            checkHoldTimeout();
            ui(this::checkActions);
            ui(this::checkFolderDwell);
            ui(()->exerciseMoves(prefs));
            ui(()->{
                if (home.items.size() % (home.grid.rows * home.grid.cols) == 0)
                    home.items.add(new Tile("-9|sample.test/.App" + home.items.size()));
                home.page = (home.items.size() - 1) / (home.grid.rows * home.grid.cols);
                home.render(false);
            });
            ui(()->{
                exerciseFreeDrop(false);
                home.page = home.pages - 2;
                home.render(false);
            });
            ui(()->{
                exerciseFreeDrop(true);
                home.page = 0;
                home.render(false);
            });
            ui(()->{
                Tile t=home.items.get(0);
                home.widgets.resize(t,2,3);
                check(t.w==1&&t.h==1&&home.grid.width(t)==home.grid.cw,"An app can still be resized");
                Tile neighbour=home.items.get(1);
                View retained=home.views.get(neighbour);
                FrameLayout layer=home.board.layers.get(home.page);
                check(move(home.items,t,neighbour,true,false),"Move fixture");
                home.reflow(true,false);
                check(home.views.get(neighbour)==retained&&home.board.layers.get(home.page)==layer,
                        "Live reorder recreated page or tile");
                move(home.items,t,neighbour,false,false);home.reflow(false,false);
                home.actions.startSelection(t);home.actions.select(home.items.get(1));
                check(home.actions.chosen.size()==2,"Multi-select");
                Tile group=combine(home.items,home.actions.chosen);
                home.actions.completeAction(group);
                check(group.group(),"Group creation");home.actions.folder(group);
            });
            SystemClock.sleep(400);
            ui(()->{
                checkFolder();
                FolderDialog dialog=(FolderDialog)home.ui.sheet;
                check(dialog.shade.getAlpha()>115 && dialog.card.getAlpha()==1f,"Folder was not dimmed or opened");
                int fill=((android.graphics.drawable.GradientDrawable)dialog.card.getBackground()).getColor().getDefaultColor();
                check(Color.alpha(fill)<48,"Opaque folder");
                home.ui.sheet.onBackPressed();
            });
            SystemClock.sleep(350);
            ui(()->{
                check(home.ui.sheet==null,"Back did not dismiss the folder");
                home.actions.folder(home.items.get(0));
            });
            SystemClock.sleep(400);
            ui(()->{
                checkFolder();
                Dialog folder=home.ui.sheet;
                View decor=folder.getWindow().getDecorView();
                long now=SystemClock.uptimeMillis();
                for(int action:new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}){
                    MotionEvent tap=MotionEvent.obtain(now,SystemClock.uptimeMillis(),action,
                            home.d(12),decor.getHeight()*.5f,0);
                    folder.dispatchTouchEvent(tap);
                    tap.recycle();
                }
            });
            SystemClock.sleep(350);
            ui(()->{
                check(home.ui.sheet==null,"Outside tap did not dismiss the folder");
                home.grid.reduceMotion=true;
                home.actions.folder(home.items.get(0));
            });
            ui(()->{
                checkFolder();
                home.ui.sheet.onBackPressed();
                check(home.ui.sheet==null,"Reduced motion close was not immediate");
                home.grid.reduceMotion=false;
                split(home.items,home.items.get(0));
                prefs.edit().putBoolean("dock",true).apply();seedDock(home.items);home.refreshGrid();
                check(home.dockItems.size()==4,"Pin favorites");
                for(Tile pin:home.dockItems)check(pin.page==DOCK,"Dock duplicates");
                home.widgets.widgets();
            });
            ui(()->{
                home.ui.close();
                WidgetHost.FullView widget=new WidgetHost.FullView(home);
                View child=new View(home);
                widget.addView(child,40,40);
                widget.measure(View.MeasureSpec.makeMeasureSpec(560,View.MeasureSpec.EXACTLY),
                               View.MeasureSpec.makeMeasureSpec(270,View.MeasureSpec.EXACTLY));
                widget.layout(0,0,560,270);
                check(child.getWidth()==560&&child.getHeight()==270&&widget.getClipToOutline(),"Widget bounds");
                // A synthetic WidgetHostView makes the view-identity regression
                // independent of optional third-party widget providers on the AVD.
                Tile tile=new Tile();tile.widget=991;tile.w=2;tile.h=2;
                home.widgets.hosts.put(tile.widget,widget);home.items.add(0,tile);home.page=0;home.reflow(false,false);
                check(home.views.get(tile)==widget&&widget.getParent()==home.board.layers.get(0),"Widget not attached");
                tile.w=3;tile.h=3;home.reflow(true,false);
                check(home.views.get(tile)==widget&&widget.getChildAt(0)==child&&widget.getVisibility()==View.VISIBLE,
                        "Resize replaced or hid widget content");
                beginMove(tile);
                touch(MotionEvent.ACTION_UP, home.grid.left(tile) + home.grid.width(tile) / 2f,
                        home.grid.top(tile) + home.grid.height(tile) / 2f);
                check(home.board.widgetEditor.isShowing() && home.ui.sheet == null, "Widget controls opened a dialog");
                float x = home.grid.left(tile) + (home.rtl() ? 1 : home.grid.width(tile) - 1);
                float y = home.grid.top(tile) + 1;
                touch(MotionEvent.ACTION_DOWN, x, y);
                check(home.board.input.sizing, "The visible resize control needs another long press");
                seedResizeInfo(tile);
                touch(MotionEvent.ACTION_MOVE, x + (home.rtl() ? home.grid.cw : -home.grid.cw), y);
                touch(MotionEvent.ACTION_UP, x + (home.rtl() ? home.grid.cw : -home.grid.cw), y);
                check(tile.w == 2 && home.views.get(tile) == widget, "Direct resize did not keep the live host");
                home.returnToHome(true);
                check(home.board.widgetEditor.isShowing() && widget.getVisibility()==View.VISIBLE, "HOME hid resized widget");
                widget.setVisibility(View.INVISIBLE);home.board.refreshWidgets();
                check(widget.getVisibility()==View.VISIBLE&&widget.getChildAt(0)==child,"Hidden widget did not recover");
            });
            ui(()->{
                Tile tile = home.items.stream().filter(t -> t.widget == 991).findFirst().orElseThrow(() -> new AssertionError("Widget fixture missing"));
                float x = home.grid.left(tile) + (home.rtl() ? home.grid.width(tile) - 1 : 1);
                float y = home.grid.top(tile) + 1;
                check(home.board.widgetEditor.hitRemove(x, y), "The remove position lost its touch area after resize");
                touch(MotionEvent.ACTION_DOWN, x, y);
                touch(MotionEvent.ACTION_MOVE, home.board.getWidth() / 2f, home.board.getHeight() / 2f);
                touch(MotionEvent.ACTION_UP, x, y);
                check(home.items.contains(tile), "A cancelled remove touch deleted the widget");
                touch(MotionEvent.ACTION_DOWN, x, y);
                touch(MotionEvent.ACTION_UP, x, y);
                check(!home.items.contains(tile) && !home.widgets.hosts.containsKey(tile.widget)
                        && home.ui.sheet == null, "The delete control did not remove the widget inline");
                // Reconstruct the persisted personal layout before a package result is available.
                home.items.removeIf(t->!t.widget()&&t.apps.get(0).startsWith("-9|"));
                home.store.save();home.apps.clear();home.items.clear();home.catalog.loaded=false;
                String valid=prefs.getString("tiles",null);
                prefs.edit().putString("tilesPrevious",valid).putString("tiles","[broken").apply();
                home.store.restore();home.store.restoreLocalApps();home.render(false);
                check(valid.equals(prefs.getString("tiles",null)),"Did not repair corrupt state");
                check(!home.apps.isEmpty(),"No launchable apps before cold discovery");
                homeKey();
                checkPageRemoval();
                home.finish();
            });
            IconStore.io.submit(() -> {}).get(10, java.util.concurrent.TimeUnit.SECONDS);
            result.putString("stream","SOUL_SMOKE_OK  Disabled alias fallback, gesture and snapshot migration, rename, single HOME viewport recovery, motion speeds, preview, alias, pinned search, offline search, double tap, widget cancellation, page memory, grayscale, empty page removal, painted 3x3 logo, hold before release, menu-to-drag, folder glass and transitions, search reveal, folder dwell, independent previews, cold restore, portrait, three swipes each way, interrupted swipes, painted icons, mirrored pages, headerless folder Back/outside, idempotent HOME, settings entry, interrupted swipe, page repair, scan guards, full-screen settings, gesture guards, RTL/LTR, search, fixed app cells, quick drop, exact empty cells, cross-page release, reload, cancel, undo, reduced motion, drag lock, groups, dock, inline widget resize and removal, widget identity and snapshot recovery\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable ex){
            result.putString("stream","SOUL_SMOKE_FAILED  "+android.util.Log.getStackTraceString(ex));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}

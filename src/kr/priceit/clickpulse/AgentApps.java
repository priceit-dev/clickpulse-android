package kr.priceit.clickpulse;

import android.content.*;
import android.content.pm.ResolveInfo;
import java.util.*;

/** The user chooses a single target. This list never leaves the phone. */
final class AgentApps {
    static final class App {
        final String pkg, label;
        final boolean allowed;
        App(String p,String l,boolean a) { pkg=p; label=l; allowed=a; }
    }
    private final MemberApp app;
    AgentApps(MemberApp a) { app=a; }
    private Set<String> allowed() {
        return new HashSet<>(app.prefs.getStringSet("allowed",Collections.emptySet()));
    }
    List<App> all() {
        Set<String> allow=allowed();
        Map<String,App> found=new HashMap<>();
        Intent main=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r:app.getPackageManager().queryIntentActivities(main,0)) {
            String pkg=r.activityInfo.packageName;
            if (!AgentRules.supported(pkg)) continue;
            String label=r.activityInfo.applicationInfo.loadLabel(app.getPackageManager()).toString().trim();
            if (label.isEmpty() || AgentRules.moneyApp(label,pkg)) continue;
            found.put(pkg,new App(pkg,label,allow.contains(pkg)));
        }
        List<App> result=new ArrayList<>(found.values());
        result.sort(Comparator.comparing(a->a.label));
        return result;
    }
    App find(String pkg) {
        for (App a:all()) if (a.pkg.equals(pkg) && a.allowed) return a;
        return null;
    }
    void choose(App a,boolean on) {
        if (!AgentRules.supported(a.pkg) || AgentRules.moneyApp(a.label,a.pkg)) return;
        Set<String> allow=allowed();
        if (on) allow.add(a.pkg); else allow.remove(a.pkg);
        SharedPreferences.Editor edit=app.prefs.edit().putStringSet("allowed",allow);
        if (on) edit.putString("target",a.pkg);
        else if (a.pkg.equals(app.prefs.getString("target",""))) edit.remove("target");
        edit.apply();
    }
}

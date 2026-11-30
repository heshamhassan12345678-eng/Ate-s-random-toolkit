package com.runasadmin;

import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Works out what an app can be given, and gives / denies it. */
final class Perms {
    private Perms() {}

    static final int RUNTIME = 0;       // normal "Allow / Don't allow" permissions: pm grant / revoke
    static final int SPECIAL = 1;       // settings-page permissions backed by an app op: appops set
    static final int ADVANCED = 2;      // ADB-level "development" permissions: pm grant
    static final int BATTERY = 3;       // battery optimisation off: deviceidle whitelist
    static final int DND = 4;           // Do Not Disturb access
    static final int NOTIF_ACCESS = 5;  // notification listener services
    static final int ACCESSIBILITY = 6; // accessibility services

    static final class Item {
        final String title;
        final String note;
        final int kind;
        final List<String> targets = new ArrayList<>(); // permission names, op names or components

        Item(String title, String note, int kind) {
            this.title = title;
            this.note = note;
            this.kind = kind;
        }
    }

    private static final String P = "android.permission.";

    /** Runtime permissions shown together, the way Android's own permission screen groups them. */
    private static final String[][] GROUPS = {
            {"Camera", "CAMERA"},
            {"Microphone", "RECORD_AUDIO"},
            {"Location", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"},
            {"Location all the time", "ACCESS_BACKGROUND_LOCATION"},
            {"Notifications", "POST_NOTIFICATIONS"},
            {"Photos and videos", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO",
                    "READ_MEDIA_VISUAL_USER_SELECTED", "ACCESS_MEDIA_LOCATION"},
            {"Music and audio", "READ_MEDIA_AUDIO"},
            {"Files and storage", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"},
            {"Contacts", "READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS"},
            {"Calendar", "READ_CALENDAR", "WRITE_CALENDAR"},
            {"Phone", "READ_PHONE_STATE", "READ_PHONE_NUMBERS", "CALL_PHONE", "ANSWER_PHONE_CALLS",
                    "ADD_VOICEMAIL", "USE_SIP", "ACCEPT_HANDOVER"},
            {"Call logs", "READ_CALL_LOG", "WRITE_CALL_LOG", "PROCESS_OUTGOING_CALLS"},
            {"SMS", "SEND_SMS", "RECEIVE_SMS", "READ_SMS", "RECEIVE_MMS", "RECEIVE_WAP_PUSH",
                    "READ_CELL_BROADCASTS"},
            {"Nearby devices", "BLUETOOTH_SCAN", "BLUETOOTH_CONNECT", "BLUETOOTH_ADVERTISE",
                    "NEARBY_WIFI_DEVICES", "UWB_RANGING", "RANGING"},
            {"Body sensors", "BODY_SENSORS"},
            {"Body sensors in the background", "BODY_SENSORS_BACKGROUND"},
            {"Physical activity", "ACTIVITY_RECOGNITION"},
    };

    private static final Map<String, String> SPECIAL_NAMES = new HashMap<>();

    static {
        SPECIAL_NAMES.put(P + "SYSTEM_ALERT_WINDOW", "Display over other apps");
        SPECIAL_NAMES.put(P + "WRITE_SETTINGS", "Modify system settings");
        SPECIAL_NAMES.put(P + "MANAGE_EXTERNAL_STORAGE", "All files access");
        SPECIAL_NAMES.put(P + "REQUEST_INSTALL_PACKAGES", "Install unknown apps");
        SPECIAL_NAMES.put(P + "PACKAGE_USAGE_STATS", "Usage access");
        SPECIAL_NAMES.put(P + "SCHEDULE_EXACT_ALARM", "Alarms and reminders");
        SPECIAL_NAMES.put(P + "MANAGE_MEDIA", "Media management");
        SPECIAL_NAMES.put(P + "USE_FULL_SCREEN_INTENT", "Full screen notifications");
        SPECIAL_NAMES.put(P + "PICTURE_IN_PICTURE", "Picture in picture");
    }

    /** Everything this app asked for that we can give, in the order it is shown. */
    static List<Item> read(PackageManager pm, String pkg) throws PackageManager.NameNotFoundException {
        @SuppressWarnings("deprecation")
        PackageInfo info = pm.getPackageInfo(pkg,
                PackageManager.GET_PERMISSIONS | PackageManager.GET_SERVICES);

        Map<String, Item> groups = new LinkedHashMap<>();
        Map<String, String> groupOf = new HashMap<>();
        for (String[] g : GROUPS) {
            groups.put(g[0], new Item(g[0], null, RUNTIME));
            for (int i = 1; i < g.length; i++) groupOf.put(P + g[i], g[0]);
        }
        List<Item> otherRuntime = new ArrayList<>();
        List<Item> special = new ArrayList<>();
        Item advanced = new Item("ADB-level system access", "Advanced: settings and logs only ADB can change", ADVANCED);
        Item battery = null;
        Item dnd = null;

        if (info.requestedPermissions != null) {
            for (String perm : info.requestedPermissions) {
                if (perm.equals(P + "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")) {
                    battery = new Item("Unrestricted battery", "Can run in the background freely", BATTERY);
                    continue;
                }
                if (perm.equals(P + "ACCESS_NOTIFICATION_POLICY")) {
                    dnd = new Item("Do Not Disturb access", null, DND);
                    continue;
                }
                PermissionInfo pi;
                try {
                    pi = pm.getPermissionInfo(perm, 0);
                } catch (PackageManager.NameNotFoundException e) {
                    continue;
                }
                int base = pi.getProtection();
                int flags = pi.getProtectionFlags();
                if (base == PermissionInfo.PROTECTION_DANGEROUS) {
                    String group = groupOf.get(perm);
                    if (group != null) {
                        groups.get(group).targets.add(perm);
                    } else {
                        Item item = new Item(label(pm, pi), null, RUNTIME);
                        item.targets.add(perm);
                        otherRuntime.add(item);
                    }
                } else if ((flags & PermissionInfo.PROTECTION_FLAG_APPOP) != 0
                        && AppOpsManager.permissionToOp(perm) != null) {
                    String name = SPECIAL_NAMES.get(perm);
                    Item item = new Item(name != null ? name : label(pm, pi), null, SPECIAL);
                    item.targets.add(AppOpsManager.permissionToOp(perm));
                    special.add(item);
                } else if ((flags & PermissionInfo.PROTECTION_FLAG_DEVELOPMENT) != 0) {
                    advanced.targets.add(perm);
                }
            }
        }

        Item accessibility = new Item("Accessibility", "Can see and control your screen", ACCESSIBILITY);
        Item notifAccess = new Item("Notification access", "Can read all your notifications", NOTIF_ACCESS);
        if (info.services != null) {
            for (ServiceInfo s : info.services) {
                String c = new ComponentName(s.packageName, s.name).flattenToString();
                if ((P + "BIND_ACCESSIBILITY_SERVICE").equals(s.permission)) accessibility.targets.add(c);
                if ((P + "BIND_NOTIFICATION_LISTENER_SERVICE").equals(s.permission)) notifAccess.targets.add(c);
            }
        }

        List<Item> out = new ArrayList<>();
        for (Item g : groups.values()) if (!g.targets.isEmpty()) out.add(g);
        out.addAll(otherRuntime);
        out.addAll(special);
        if (battery != null) out.add(battery);
        if (dnd != null) out.add(dnd);
        if (!notifAccess.targets.isEmpty()) out.add(notifAccess);
        if (!accessibility.targets.isEmpty()) out.add(accessibility);
        if (!advanced.targets.isEmpty()) out.add(advanced);
        return out;
    }

    private static String label(PackageManager pm, PermissionInfo pi) {
        CharSequence l = pi.loadLabel(pm);
        String s = l == null ? pi.name : l.toString();
        if (s.isEmpty() || s.equals(pi.name)) {
            s = pi.name.substring(pi.name.lastIndexOf('.') + 1).replace('_', ' ').toLowerCase();
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * Gives the app every item in {@code chosen} and denies the rest. Denied runtime permissions get
     * the "user fixed" flag (what "Don't ask again" sets), so the app's requests are refused
     * silently instead of showing a dialog.
     */
    static void apply(String pkg, List<Item> items, Set<Item> chosen) throws Exception {
        StringBuilder s = new StringBuilder();
        String u = " --user " + (android.os.Process.myUid() / 100000) + " "; // this Android user only
        List<String> denied = new ArrayList<>();
        boolean flagsCommand = Build.VERSION.SDK_INT >= 33; // pm set-permission-flags exists from 13
        for (Item item : items) {
            boolean give = chosen.contains(item);
            switch (item.kind) {
                case RUNTIME:
                    for (String perm : item.targets) {
                        if (give) {
                            s.append("cmd package grant" + u).append(pkg).append(' ').append(perm).append('\n');
                        } else {
                            s.append("cmd package revoke" + u).append(pkg).append(' ').append(perm).append('\n');
                            if (flagsCommand) {
                                s.append("cmd package set-permission-flags" + u).append(pkg).append(' ')
                                        .append(perm).append(" user-set user-fixed\n");
                            } else {
                                denied.add(perm);
                            }
                        }
                    }
                    break;
                case SPECIAL:
                    if (!give) break;
                    for (String op : item.targets) {
                        s.append("cmd appops set" + u).append(pkg).append(' ').append(op).append(" allow\n");
                    }
                    break;
                case ADVANCED:
                    if (!give) break;
                    for (String perm : item.targets) {
                        s.append("cmd package grant" + u).append(pkg).append(' ').append(perm).append('\n');
                    }
                    break;
                case BATTERY:
                    if (give) s.append("cmd deviceidle whitelist +").append(pkg).append('\n');
                    break;
                case DND:
                    if (give) s.append("cmd notification allow_dnd ").append(pkg).append('\n');
                    break;
                case NOTIF_ACCESS:
                    if (!give) break;
                    for (String c : item.targets) {
                        s.append("cmd notification allow_listener '").append(c).append("'\n");
                    }
                    break;
                case ACCESSIBILITY:
                    if (!give) break;
                    // Android 13+ blocks accessibility for sideloaded apps ("Restricted setting").
                    if (Build.VERSION.SDK_INT >= 33) {
                        s.append("cmd appops set" + u).append(pkg).append(" ACCESS_RESTRICTED_SETTINGS allow\n");
                    }
                    for (String c : item.targets) {
                        s.append("c='").append(c).append("'\n")
                                .append("cur=$(settings get secure enabled_accessibility_services)\n")
                                .append("case \"$cur\" in null|'') new=\"$c\" ;; *\"$c\"*) new=\"$cur\" ;; *) new=\"$cur:$c\" ;; esac\n")
                                .append("settings put secure enabled_accessibility_services \"$new\"\n");
                    }
                    s.append("settings put secure accessibility_enabled 1\n");
                    break;
            }
        }
        // Stop Android from quietly taking the permissions back if the app goes unused for a while.
        s.append("cmd appops set" + u).append(pkg).append(" AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore\n");

        Root.sh(s.toString());
        if (!denied.isEmpty()) {
            try {
                Root.fixDeniedLegacy(pkg, denied);
            } catch (Throwable t) {
                Log.w("RunAsAdmin", "Couldn't mark denied permissions as fixed", t);
            }
        }
    }
}

package ca.stirlingelectrical.app;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.app.Activity;
import android.speech.RecognizerIntent;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.annotation.ActivityCallback;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Build;
import android.app.PendingIntent;
import android.content.pm.PackageInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import android.content.ContentProviderOperation;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CallLog;
import android.provider.ContactsContract;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.util.ArrayList;

@CapacitorPlugin(
    name = "StirlingPhone",
    permissions = {
        @Permission(alias = "contacts", strings = { Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS }),
        @Permission(alias = "calls", strings = { Manifest.permission.READ_CALL_LOG }),
        @Permission(alias = "sms", strings = { Manifest.permission.READ_SMS }),
        @Permission(alias = "bt", strings = { "android.permission.BLUETOOTH_CONNECT" }),
        @Permission(alias = "notify", strings = { "android.permission.POST_NOTIFICATIONS" }),
        @Permission(alias = "location", strings = { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }),
        @Permission(alias = "bglocation", strings = { "android.permission.ACCESS_BACKGROUND_LOCATION" })
    }
)
public class StirlingPhone extends Plugin {

    @PluginMethod
    public void info(PluginCall call) {
        JSObject r = new JSObject();
        r.put("native", true);
        r.put("version", 3);
        try {
            PackageInfo pi = getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0);
            r.put("versionCode", Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
        } catch (Exception e) {}
        call.resolve(r);
    }

    // ---- talk to type: the phone's own voice box, gives back the words ----
    @PluginMethod
    public void listen(PluginCall call) {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-CA");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, call.getString("prompt", "Talk now"));
        try {
            startActivityForResult(call, i, "listenDone");
        } catch (Exception e) {
            call.reject("no speech app found");
        }
    }

    @ActivityCallback
    private void listenDone(PluginCall call, ActivityResult result) {
        if (call == null) return;
        String t = "";
        if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
            ArrayList<String> a = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (a != null && a.size() > 0) t = a.get(0);
        }
        JSObject r = new JSObject();
        r.put("text", t);
        call.resolve(r);
    }

    // ---- save a contact straight into the phone ----
    @PluginMethod
    public void saveContact(PluginCall call) {
        if (getPermissionState("contacts") != PermissionState.GRANTED) {
            requestPermissionForAlias("contacts", call, "contactsDone");
            return;
        }
        doSave(call);
    }

    @PermissionCallback
    private void contactsDone(PluginCall call) {
        if (getPermissionState("contacts") == PermissionState.GRANTED) doSave(call);
        else call.reject("Contacts permission was not allowed");
    }

    private void doSave(PluginCall call) {
        String name = call.getString("name", "");
        String phone = call.getString("phone", "");
        String email = call.getString("email", "");
        String note = call.getString("note", "");
        try {
            String group = call.getString("group", "");
            String[] acct = new String[] { null, null };
            long gid = -1;
            if (group != null && group.length() > 0) {
                long[] g = findGroup(group, acct);
                gid = g[0];
            }
            ArrayList<ContentProviderOperation> ops = new ArrayList<>();
            ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, acct[1])
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, acct[0]).build());
            if (gid > 0) {
                ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID, gid).build());
            }
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name).build());
            if (phone != null && phone.length() > 0) {
                ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build());
            }
            if (email != null && email.length() > 0) {
                ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                    .withValue(ContactsContract.CommonDataKinds.Email.TYPE, ContactsContract.CommonDataKinds.Email.TYPE_WORK).build());
            }
            if (note != null && note.length() > 0) {
                ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Note.NOTE, note).build());
            }
            getContext().getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
            JSObject r = new JSObject();
            r.put("saved", true);
            call.resolve(r);
        } catch (Exception e) {
            call.reject("Could not save the contact: " + e.getMessage());
        }
    }

    // find the "Customers" group (label); make it if needed, in the same account as your other labels
    private long[] findGroup(String title, String[] acct) {
        android.content.ContentResolver cr = getContext().getContentResolver();
        Cursor c = null;
        String bestName = null, bestType = null;
        try {
            c = cr.query(ContactsContract.Groups.CONTENT_URI,
                new String[] { ContactsContract.Groups._ID, ContactsContract.Groups.TITLE, ContactsContract.Groups.ACCOUNT_NAME, ContactsContract.Groups.ACCOUNT_TYPE, ContactsContract.Groups.DELETED },
                null, null, null);
            while (c != null && c.moveToNext()) {
                if (c.getInt(4) != 0) continue;
                String t = c.getString(1), an = c.getString(2), at = c.getString(3);
                if (title.equalsIgnoreCase(t)) { acct[0] = an; acct[1] = at; return new long[] { c.getLong(0) }; }
                if (at != null && (bestType == null || at.equals("com.google"))) { bestName = an; bestType = at; }
            }
        } catch (Exception e) {
        } finally { if (c != null) c.close(); }
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(ContactsContract.Groups.TITLE, title);
            v.put(ContactsContract.Groups.GROUP_VISIBLE, 1);
            v.put(ContactsContract.Groups.ACCOUNT_NAME, bestName);
            v.put(ContactsContract.Groups.ACCOUNT_TYPE, bestType);
            Uri u = cr.insert(ContactsContract.Groups.CONTENT_URI, v);
            acct[0] = bestName; acct[1] = bestType;
            if (u != null) return new long[] { android.content.ContentUris.parseId(u) };
        } catch (Exception e) {}
        return new long[] { -1 };
    }

    // ---- every contact with a phone number, and whether it already has the label ----
    @PluginMethod
    public void listContacts(PluginCall call) {
        if (getPermissionState("contacts") != PermissionState.GRANTED) {
            requestPermissionForAlias("contacts", call, "listDone");
            return;
        }
        doList(call);
    }

    @PermissionCallback
    private void listDone(PluginCall call) {
        if (getPermissionState("contacts") == PermissionState.GRANTED) doList(call);
        else call.reject("Contacts permission was not allowed");
    }

    private void doList(PluginCall call) {
        String group = call.getString("group", "Customers");
        Cursor c = null;
        try {
            java.util.HashSet<Long> tagged = new java.util.HashSet<>();
            String in = groupIds(group);
            if (in.length() > 0) {
                c = getContext().getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                    new String[] { ContactsContract.Data.CONTACT_ID },
                    ContactsContract.Data.MIMETYPE + "=? AND " + ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID + " IN (" + in + ")",
                    new String[] { ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE }, null);
                while (c != null && c.moveToNext()) tagged.add(c.getLong(0));
                if (c != null) c.close();
            }
            java.util.LinkedHashMap<Long, JSObject> m = new java.util.LinkedHashMap<>();
            java.util.HashMap<Long, JSArray> nums = new java.util.HashMap<>();
            c = getContext().getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[] { ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER },
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC");
            while (c != null && c.moveToNext()) {
                long id = c.getLong(0);
                if (!m.containsKey(id)) {
                    JSObject o = new JSObject();
                    o.put("id", String.valueOf(id));
                    o.put("name", c.getString(1) == null ? "" : c.getString(1));
                    o.put("tagged", tagged.contains(id));
                    m.put(id, o);
                    nums.put(id, new JSArray());
                }
                if (c.getString(2) != null) nums.get(id).put(c.getString(2));
            }
            JSArray out = new JSArray();
            for (Long id : m.keySet()) { JSObject o = m.get(id); o.put("phones", nums.get(id)); out.put(o); }
            JSObject r = new JSObject();
            r.put("contacts", out);
            call.resolve(r);
        } catch (Exception e) {
            call.reject("Could not read contacts: " + e.getMessage());
        } finally { if (c != null) c.close(); }
    }

    // ---- put the label on (or take it off) one contact. Nothing else on the contact is touched ----
    @PluginMethod
    public void labelContact(PluginCall call) {
        if (getPermissionState("contacts") != PermissionState.GRANTED) { call.reject("Contacts permission was not allowed"); return; }
        String group = call.getString("group", "Customers");
        boolean on = Boolean.TRUE.equals(call.getBoolean("on", true));
        long id;
        try { id = Long.parseLong(call.getString("id", "")); } catch (Exception e) { call.reject("No contact"); return; }
        android.content.ContentResolver cr = getContext().getContentResolver();
        Cursor c = null;
        try {
            if (!on) {
                String in = groupIds(group);
                if (in.length() > 0) cr.delete(ContactsContract.Data.CONTENT_URI,
                    ContactsContract.Data.CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=? AND " + ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID + " IN (" + in + ")",
                    new String[] { String.valueOf(id), ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE });
                call.resolve();
                return;
            }
            // a label only works on a contact saved in the same account, so prefer the Google copy
            long raw = -1; String an = null, at = null; int best = 0;
            c = cr.query(ContactsContract.RawContacts.CONTENT_URI,
                new String[] { ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_NAME, ContactsContract.RawContacts.ACCOUNT_TYPE },
                ContactsContract.RawContacts.CONTACT_ID + "=? AND " + ContactsContract.RawContacts.DELETED + "=0",
                new String[] { String.valueOf(id) }, null);
            while (c != null && c.moveToNext()) {
                String t = c.getString(2);
                int score = "com.google".equals(t) ? 3 : t != null && (t.startsWith("com.osp.app.signin") || t.startsWith("vnd.sec.contact.phone")) ? 2 : t == null ? 1 : 0;
                if (score > best) { best = score; raw = c.getLong(0); an = c.getString(1); at = t; }
            }
            if (c != null) { c.close(); c = null; }
            if (raw < 0) { call.reject("This contact is saved somewhere that has no labels"); return; }
            long gid = groupIn(group, an, at);
            if (gid < 0) { call.reject("Could not make the label"); return; }
            c = cr.query(ContactsContract.Data.CONTENT_URI, new String[] { ContactsContract.Data._ID },
                ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=? AND " + ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID + "=?",
                new String[] { String.valueOf(raw), ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE, String.valueOf(gid) }, null);
            boolean has = c != null && c.moveToFirst();
            if (!has) {
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(ContactsContract.Data.RAW_CONTACT_ID, raw);
                v.put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE);
                v.put(ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID, gid);
                if (cr.insert(ContactsContract.Data.CONTENT_URI, v) == null) { call.reject("Could not add the label"); return; }
            }
            call.resolve();
        } catch (Exception e) {
            call.reject("Could not change the label: " + e.getMessage());
        } finally { if (c != null) c.close(); }
    }

    // ids of every group with this name, as "1,2,3"
    private String groupIds(String title) {
        StringBuilder b = new StringBuilder();
        Cursor c = null;
        try {
            c = getContext().getContentResolver().query(ContactsContract.Groups.CONTENT_URI,
                new String[] { ContactsContract.Groups._ID, ContactsContract.Groups.TITLE }, ContactsContract.Groups.DELETED + "=0", null, null);
            while (c != null && c.moveToNext()) if (title.equalsIgnoreCase(c.getString(1))) { if (b.length() > 0) b.append(","); b.append(c.getLong(0)); }
        } finally { if (c != null) c.close(); }
        return b.toString();
    }

    // the group with this name in this account; made if it is not there
    private long groupIn(String title, String an, String at) {
        android.content.ContentResolver cr = getContext().getContentResolver();
        Cursor c = null;
        try {
            c = cr.query(ContactsContract.Groups.CONTENT_URI,
                new String[] { ContactsContract.Groups._ID, ContactsContract.Groups.TITLE, ContactsContract.Groups.ACCOUNT_NAME, ContactsContract.Groups.ACCOUNT_TYPE },
                ContactsContract.Groups.DELETED + "=0", null, null);
            while (c != null && c.moveToNext())
                if (title.equalsIgnoreCase(c.getString(1)) && java.util.Objects.equals(an, c.getString(2)) && java.util.Objects.equals(at, c.getString(3))) return c.getLong(0);
        } finally { if (c != null) c.close(); }
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(ContactsContract.Groups.TITLE, title);
        v.put(ContactsContract.Groups.GROUP_VISIBLE, 1);
        v.put(ContactsContract.Groups.ACCOUNT_NAME, an);
        v.put(ContactsContract.Groups.ACCOUNT_TYPE, at);
        Uri u = cr.insert(ContactsContract.Groups.CONTENT_URI, v);
        return u == null ? -1 : android.content.ContentUris.parseId(u);
    }

    private String contactName(String number) {
        if (number == null || number.length() == 0) return "";
        if (getPermissionState("contacts") != PermissionState.GRANTED) return "";
        Cursor c = null;
        try {
            Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            c = getContext().getContentResolver().query(u, new String[] { ContactsContract.PhoneLookup.DISPLAY_NAME }, null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception e) {
        } finally {
            if (c != null) c.close();
        }
        return "";
    }

    // ---- recent calls ----
    @PluginMethod
    public void recentCalls(PluginCall call) {
        if (getPermissionState("calls") != PermissionState.GRANTED) {
            requestPermissionForAlias("calls", call, "callsDone");
            return;
        }
        doCalls(call);
    }

    @PermissionCallback
    private void callsDone(PluginCall call) {
        if (getPermissionState("calls") == PermissionState.GRANTED) doCalls(call);
        else call.reject("Call log permission was not allowed");
    }

    private void doCalls(PluginCall call) {
        int limit = call.getInt("limit", 40);
        JSArray out = new JSArray();
        Cursor c = null;
        try {
            c = getContext().getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[] { CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.DURATION },
                null, null, CallLog.Calls.DATE + " DESC");
            int n = 0;
            while (c != null && c.moveToNext() && n < limit) {
                JSObject o = new JSObject();
                o.put("number", c.getString(0));
                o.put("name", c.getString(1) == null ? "" : c.getString(1));
                o.put("date", c.getLong(2));
                o.put("type", c.getInt(3));
                o.put("duration", c.getLong(4));
                out.put(o);
                n++;
            }
        } catch (Exception e) {
            call.reject("Could not read calls: " + e.getMessage());
            return;
        } finally {
            if (c != null) c.close();
        }
        JSObject r = new JSObject();
        r.put("calls", out);
        call.resolve(r);
    }

    // ---- recent texts (inbox) ----
    @PluginMethod
    public void recentTexts(PluginCall call) {
        if (getPermissionState("sms") != PermissionState.GRANTED) {
            requestPermissionForAlias("sms", call, "smsDone");
            return;
        }
        doTexts(call);
    }

    @PermissionCallback
    private void smsDone(PluginCall call) {
        if (getPermissionState("sms") == PermissionState.GRANTED) doTexts(call);
        else call.reject("Text message permission was not allowed");
    }

    private void doTexts(PluginCall call) {
        int limit = call.getInt("limit", 40);
        JSArray out = new JSArray();
        Cursor c = null;
        try {
            c = getContext().getContentResolver().query(Uri.parse("content://sms/inbox"),
                new String[] { "address", "body", "date" }, null, null, "date DESC");
            int n = 0;
            while (c != null && c.moveToNext() && n < limit) {
                JSObject o = new JSObject();
                String a = c.getString(0);
                o.put("number", a);
                o.put("body", c.getString(1));
                o.put("date", c.getLong(2));
                o.put("name", contactName(a));
                out.put(o);
                n++;
            }
        } catch (Exception e) {
            call.reject("Could not read texts: " + e.getMessage());
            return;
        } finally {
            if (c != null) c.close();
        }
        JSObject r = new JSObject();
        r.put("texts", out);
        call.resolve(r);
    }

    private SharedPreferences prefs() { return getContext().getSharedPreferences("stirling", 0); }

    // ---- open another app (QuickBooks Time) ----
    @PluginMethod
    public void openApp(PluginCall call) {
        String pkg = call.getString("pkg", TruckReceiver.QBT);
        Intent i = getContext().getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) { call.reject("not installed"); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
        call.resolve();
    }

    // ---- truck Bluetooth + home spot ----
    @PluginMethod
    public void clockSettings(PluginCall call) {
        SharedPreferences p = prefs();
        JSObject r = new JSObject();
        r.put("truck", p.getString("truck", ""));
        float hl = p.getFloat("homeLat", 999f);
        r.put("home", hl < 900f);
        r.put("bt", Build.VERSION.SDK_INT < 31 || getPermissionState("bt") == PermissionState.GRANTED);
        r.put("notify", Build.VERSION.SDK_INT < 33 || getPermissionState("notify") == PermissionState.GRANTED);
        r.put("location", getPermissionState("location") == PermissionState.GRANTED);
        r.put("bglocation", Build.VERSION.SDK_INT < 29 || getPermissionState("bglocation") == PermissionState.GRANTED);
        call.resolve(r);
    }

    @PluginMethod
    public void askPermission(PluginCall call) {
        String a = call.getString("alias", "bt");
        if (getPermissionState(a) == PermissionState.GRANTED) { call.resolve(); return; }
        requestPermissionForAlias(a, call, "askDone");
    }

    @PermissionCallback
    private void askDone(PluginCall call) {
        JSObject r = new JSObject();
        r.put("granted", getPermissionState(call.getString("alias", "bt")) == PermissionState.GRANTED);
        call.resolve(r);
    }

    @PluginMethod
    public void pairedDevices(PluginCall call) {
        JSArray out = new JSArray();
        try {
            BluetoothManager bm = (BluetoothManager) getContext().getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm.getAdapter();
            if (ad != null) {
                for (BluetoothDevice d : ad.getBondedDevices()) {
                    JSObject o = new JSObject();
                    o.put("name", d.getName() == null ? d.getAddress() : d.getName());
                    o.put("address", d.getAddress());
                    out.put(o);
                }
            }
        } catch (SecurityException e) {
            call.reject("Bluetooth permission was not allowed");
            return;
        } catch (Exception e) {
            call.reject("Could not read Bluetooth devices: " + e.getMessage());
            return;
        }
        JSObject r = new JSObject();
        r.put("devices", out);
        call.resolve(r);
    }

    @PluginMethod
    public void setTruck(PluginCall call) {
        prefs().edit().putString("truck", call.getString("name", "")).apply();
        call.resolve();
    }

    @PluginMethod
    public void setHome(PluginCall call) {
        Double lat = call.getDouble("lat"), lng = call.getDouble("lng");
        if (lat == null || lng == null) { prefs().edit().remove("homeLat").remove("homeLng").apply(); call.resolve(); return; }
        prefs().edit().putFloat("homeLat", lat.floatValue()).putFloat("homeLng", lng.floatValue()).apply();
        call.resolve();
    }

    @PluginMethod
    public void testNotify(PluginCall call) {
        TruckReceiver.notifyQbt(getContext(), 3, "🚚 Test", "Tap to clock in");
        call.resolve();
    }

    // ---- which days to remind (booked days, minus holidays) ----
    @PluginMethod
    public void setWorkDays(PluginCall call) {
        prefs().edit().putString("workdays", call.getString("days", "")).putString("holidays", call.getString("holidays", "")).apply();
        call.resolve();
    }

    // ---- flashlight, any lens ----
    @PluginMethod
    public void torch(PluginCall call) {
        boolean on = call.getBoolean("on", true);
        try {
            CameraManager cm = (CameraManager) getContext().getSystemService(Context.CAMERA_SERVICE);
            String best = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics c = cm.getCameraCharacteristics(id);
                Boolean fl = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer face = c.get(CameraCharacteristics.LENS_FACING);
                if (fl != null && fl && face != null && face == CameraCharacteristics.LENS_FACING_BACK) { best = id; break; }
            }
            if (best == null) { call.reject("no flash"); return; }
            cm.setTorchMode(best, on);
            call.resolve();
        } catch (Exception e) {
            call.reject("Light: " + e.getMessage());
        }
    }

    // ---- open a web link outside the app (downloads) ----
    @PluginMethod
    public void openUrl(PluginCall call) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(call.getString("url", "")));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    // ---- job site geofences: "you're at the job" even with the app closed ----
    @PluginMethod
    public void setJobSites(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) { call.reject("location"); return; }
        try {
            JSArray arr = call.getArray("sites");
            GeofencingClient gc = LocationServices.getGeofencingClient(getContext());
            Intent it = new Intent(getContext(), GeofenceReceiver.class);
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pi = PendingIntent.getBroadcast(getContext(), 77, it, fl);
            gc.removeGeofences(pi);
            if (arr == null || arr.length() == 0) { call.resolve(); return; }
            GeofencingRequest.Builder b = new GeofencingRequest.Builder().setInitialTrigger(0);
            SharedPreferences.Editor ed = prefs().edit();
            int n = 0;
            for (int k = 0; k < arr.length() && n < 90; k++) {
                JSONObject o = arr.getJSONObject(k);
                String id = o.optString("id", "");
                if (id.length() == 0) continue;
                ed.putString("site_" + id, o.optString("name", id));
                b.addGeofence(new Geofence.Builder().setRequestId(id)
                    .setCircularRegion(o.getDouble("lat"), o.getDouble("lng"), (float) o.optDouble("r", 150))
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER).build());
                n++;
            }
            ed.apply();
            if (n == 0) { call.resolve(); return; }
            final int count = n;
            gc.addGeofences(b.build(), pi)
                .addOnSuccessListener(v -> { JSObject r = new JSObject(); r.put("count", count); call.resolve(r); })
                .addOnFailureListener(e -> call.reject("Geofence: " + e.getMessage()));
        } catch (SecurityException e) {
            call.reject("location");
        } catch (Exception e) {
            call.reject("Geofence: " + e.getMessage());
        }
    }

    // ---- time clock: route trail while clocked in ----
    @PluginMethod
    public void startTracking(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) { call.reject("location"); return; }
        Intent i = new Intent(getContext(), TrackService.class);
        i.putExtra("label", call.getString("label", ""));
        prefs().edit().putBoolean("tracking", true).apply();
        if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(i); else getContext().startService(i);
        call.resolve();
    }

    @PluginMethod
    public void stopTracking(PluginCall call) {
        prefs().edit().putBoolean("tracking", false).apply();
        getContext().stopService(new Intent(getContext(), TrackService.class));
        call.resolve();
    }

    @PluginMethod
    public void getTrack(PluginCall call) {
        String day = call.getString("day", TrackService.today());
        JSArray out = new JSArray();
        File f = TrackService.dayFile(getContext(), day);
        if (f.exists()) {
            try {
                BufferedReader r = new BufferedReader(new FileReader(f));
                String line;
                while ((line = r.readLine()) != null) {
                    String[] p = line.split(",");
                    if (p.length < 3) continue;
                    JSArray pt = new JSArray();
                    pt.put(Long.parseLong(p[0]));
                    pt.put(Double.parseDouble(p[1]));
                    pt.put(Double.parseDouble(p[2]));
                    pt.put(p.length > 3 ? Integer.parseInt(p[3]) : 0);
                    out.put(pt);
                }
                r.close();
            } catch (Exception e) {}
        }
        JSObject res = new JSObject();
        res.put("points", out);
        res.put("tracking", prefs().getBoolean("tracking", false));
        call.resolve(res);
    }

    // a pop-up tap can ask the app to open the clock
    @PluginMethod
    public void takePending(PluginCall call) {
        String p = prefs().getString("pending", "");
        prefs().edit().remove("pending").apply();
        JSObject r = new JSObject();
        r.put("action", p);
        call.resolve(r);
    }
}

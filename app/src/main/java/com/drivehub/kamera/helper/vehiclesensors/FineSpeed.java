package com.drivehub.kamera.helper.vehiclesensors;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import com.drivehub.kamera.dev.DevRuntimeLog;
import com.drivehub.kamera.settings.UiPrefs;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;

/**
 * Speed with decimals for parking, read only: Android's standard car speed or the wheels, whichever {@link SpeedJudge}
 * finds in agreement with the usual whole number. Without one everything stays as it was. Runs while the cameras are shown.
 */
public final class FineSpeed {
    /** Android's PERF_VEHICLE_SPEED, and the two front wheels, which are not driven. */
    private static final int SPEED = 0x11600207;
    private static final int[] WHEELS = {0x2160a1cd, 0x2160a1cf};
    private static final String KEY = "fineSpeedSource";
    private static final String[] NAMES = {"capteur", "propriété", "roues"};
    private static final long EVERY_MS = 50, OLD_MS = 400;

    private final SharedPreferences prefs;
    private final CarServiceConnection connection;
    /** One thread for the whole app, however often the screen is made anew. */
    private static Handler shared;
    private final Handler io;
    private final SpeedJudge[] judges = {new SpeedJudge(), new SpeedJudge(), new SpeedJudge()};
    private final boolean[] dead = new boolean[3];
    private final double[] reading = new double[3];
    private Object sensors, properties;
    private Object listener;
    private Method latest, get;
    private int form;
    private int told;
    private long toldMs;
    private volatile int generation;
    private volatile double event = Double.NaN;
    private volatile long eventMs;
    private volatile double kmh = Double.NaN;
    private volatile long kmhMs;
    private volatile int source = -1;

    public FineSpeed(Context context) {
        Context app = context.getApplicationContext();
        prefs = UiPrefs.getPrefs(app);
        connection = new CarServiceConnection(() -> CarApiFactory.create(app), SystemClock::elapsedRealtime);
        String[] kept = String.valueOf(prefs.getString(KEY, "")).split(":");
        if (kept.length == 2) try { judges[Integer.parseInt(kept[0])].trust(Double.parseDouble(kept[1])); source = Integer.parseInt(kept[0]); } catch (RuntimeException damaged) { source = -1; }
        synchronized (FineSpeed.class) {
            if (shared == null) { HandlerThread thread = new HandlerThread("FineSpeed"); thread.start(); shared = new Handler(thread.getLooper()); }
            io = shared;
        }
    }
    public void start() { int token = ++generation; io.post(() -> tick(token)); }
    public void stop() { ++generation; kmh = Double.NaN; io.post(this::release); }

    /** Better than the whole number when possible, otherwise just that. Never negative; NaN stays NaN. */
    public double kmh(float usual) {
        double fine = kmh;
        return Double.isFinite(fine) && SystemClock.elapsedRealtime() - kmhMs < OLD_MS && Math.abs(fine - usual) <= 1.6 ? fine : usual;
    }
    /** True when speeds below one km/h are measured as well. */
    public boolean active() { return Double.isFinite(kmh) && SystemClock.elapsedRealtime() - kmhMs < OLD_MS; }

    private void tick(int token) {
        if (token != generation) return;
        try { look(); }
        catch (Exception | LinkageError failure) { release(); connection.failed(failure); }
        if (token == generation && !(dead[0] && dead[1] && dead[2])) io.postDelayed(() -> tick(token), EVERY_MS);
    }
    private void look() throws Exception {
        if (!connection.ready()) return;
        if (sensors == null && properties == null) connect();
        double usual = VehicleSpeedReader.readSpeedKmhOrNaN();
        long now = SystemClock.elapsedRealtime();
        for (int i = 0; i < 3; i++) {
            reading[i] = Double.NaN;
            // Once one is trusted the others are left alone.
            if (dead[i] || source >= 0 && source != i) continue;
            try { reading[i] = i == 0 ? sensor(now) : i == 1 ? property(SPEED) : (property(WHEELS[0]) + property(WHEELS[1])) / 2; }
            catch (Exception | LinkageError absent) { dead[i] = true; DevRuntimeLog.add("Vitesse", NAMES[i] + " : " + CarServiceConnection.cause(absent)); continue; }
            judges[i].feed(usual, reading[i]);
            if (judges[i].hopeless()) { dead[i] = true; DevRuntimeLog.add("Vitesse", NAMES[i] + " : jamais d'accord avec le compteur"); }
        }
        if (source >= 0 && !judges[source].trusted()) { DevRuntimeLog.add("Vitesse", NAMES[source] + " ne correspond plus"); source = -1; prefs.edit().remove(KEY).apply(); }
        for (int i = 0; i < 3 && source < 0; i++) if (judges[i].trusted()) {
            source = i;
            prefs.edit().putString(KEY, i + ":" + judges[i].unit()).apply();
            DevRuntimeLog.add("Vitesse", NAMES[i] + " retenue, unité × " + judges[i].unit());
        }
        if (source >= 0 && Double.isFinite(reading[source])) { kmh = judges[source].best(usual, reading[source]); kmhMs = now; }
        // A few lines while manoeuvring: enough to see afterwards how good each of them is.
        if (usual > 0 && usual < 12 && told < 60 && now - toldMs > 1000) {
            toldMs = now; told++;
            DevRuntimeLog.add("Vitesse", String.format(Locale.ROOT, "%.0f km/h, capteur %.3f, propriété %.3f, roues %.3f", usual, reading[0], reading[1], reading[2]));
        }
    }
    private void connect() throws Exception {
        try { sensors = connection.manager("sensor"); if (sensors != null) subscribe(); }
        catch (Exception | LinkageError absent) { dead[0] = true; DevRuntimeLog.add("Vitesse", "capteur : " + CarServiceConnection.cause(absent)); }
        try { properties = connection.manager("property"); }
        catch (Exception | LinkageError absent) { dead[1] = dead[2] = true; }
        if (sensors == null) dead[0] = true;
        if (properties == null) { dead[1] = dead[2] = true; return; }
        // SAIC's own, then Android's newer and older ones.
        Class<?> type = properties.getClass();
        try { get = type.getMethod("getGlobalProperty", Class.class, int.class); form = 0; }
        catch (NoSuchMethodException notSaic) {
            try { get = type.getMethod("getProperty", Class.class, int.class, int.class); form = 1; }
            catch (NoSuchMethodException old) { get = type.getMethod("getProperty", int.class, int.class); form = 2; }
        }
    }
    private void subscribe() throws Exception {
        latest = sensors.getClass().getMethod("getLatestSensorEvent", int.class);
        for (Method m : sensors.getClass().getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (!m.getName().equals("registerListener") || p.length != 3 || !p[0].isInterface()) continue;
            listener = Proxy.newProxyInstance(p[0].getClassLoader(), new Class<?>[]{p[0]}, (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) return method.getName().equals("hashCode") ? (Object) System.identityHashCode(proxy) : method.getName().equals("equals") ? (Object) (args[0] == proxy) : "MG4Eye speed listener";
                if (method.getName().equals("onSensorChanged") && args != null && args.length == 1) try { event = value(args[0]); eventMs = SystemClock.elapsedRealtime(); } catch (ReflectiveOperationException | RuntimeException other) { event = Double.NaN; }
                return null;
            });
            m.invoke(sensors, listener, SPEED, 10);
            return;
        }
    }
    private static double value(Object e) throws ReflectiveOperationException {
        if (e == null || (Integer) e.getClass().getField("sensorType").get(e) != SPEED) return Double.NaN;
        float[] v = (float[]) e.getClass().getField("floatValues").get(e);
        return v == null || v.length == 0 ? Double.NaN : v[0];
    }
    private double sensor(long now) throws Exception {
        // A steady speed sends no new event: the last one stays true.
        if (Double.isFinite(event) && now - eventMs < 250) return event;
        double read = value(latest.invoke(sensors, SPEED));
        return Double.isFinite(read) ? read : event;
    }
    private double property(int id) throws Exception {
        Object v = form == 0 ? get.invoke(properties, Float.class, id) : form == 1 ? get.invoke(properties, Float.class, id, 0) : get.invoke(properties, id, 0);
        if (v == null) return Double.NaN;
        if (v instanceof Float) return (Float) v;
        Object status = v.getClass().getMethod("getStatus").invoke(v), raw = v.getClass().getMethod("getValue").invoke(v);
        return status instanceof Integer && (Integer) status != 0 || !(raw instanceof Float) ? Double.NaN : (Float) raw;
    }
    private void release() {
        if (sensors != null && listener != null) for (Method m : sensors.getClass().getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (m.getName().equals("unregisterListener") && p.length == 1 && p[0].isInstance(listener)) try { m.invoke(sensors, listener); } catch (Exception | LinkageError gone) { break; }
        }
        sensors = properties = listener = null; latest = get = null; event = Double.NaN;
        connection.close();
    }
}

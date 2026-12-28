package android.os;
public class SystemClock { public static volatile long fixed=-1; public static long elapsedRealtime(){return fixed>=0?fixed:System.nanoTime()/1000000;} public static long uptimeMillis(){return elapsedRealtime();} public static long elapsedRealtimeNanos(){return elapsedRealtime()*1000000;} }

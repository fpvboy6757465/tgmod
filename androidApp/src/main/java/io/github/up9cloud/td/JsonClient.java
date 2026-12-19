package io.github.up9cloud.td;
public final class JsonClient {
    static {
        System.loadLibrary("tdjson");
    }
    public static native long td_json_client_create();
    public static native void td_json_client_send(long client, String request);
    public static native String td_json_client_receive(long client, double timeout);
    public static native String td_json_client_execute(long client, String request);
    public static native void td_json_client_destroy(long client);
}

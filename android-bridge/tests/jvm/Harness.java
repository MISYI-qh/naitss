package com.misyi.naitss;

import java.util.*;

public class Harness {
    public static class Bridge {
        final Deque<String> llm = new ArrayDeque<>();
        final List<String> performed = new ArrayList<>(), events = new ArrayList<>();
        String screen = "{\"package\":\"com.test\",\"root\":{\"id\":0,\"class\":\"FrameLayout\",\"bounds\":[0,0,1080,2400],\"children\":["
            + "{\"id\":1,\"class\":\"android.widget.Button\",\"text\":\"Cari\",\"bounds\":[100,200,300,300],\"clickable\":true}]}}";
        public String observe() { return screen; }
        public String perform(String a) { performed.add(a); return ""; }
        public boolean confirm(String r, String a) { return true; }
        public String ask(String q) { return null; }
        public void notify(String e) { events.add(e); }
        public String http(String req) {
            String r = llm.poll();
            return r == null ? "!ERR:antrean habis" : r;
        }
    }

    static String openai(String content) {
        return "{\"choices\":[{\"message\":{\"content\":\"" + content.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}}]}";
    }

    public static void main(String[] args) {
        System.loadLibrary("naitss_jni");
        Bridge b = new Bridge();
        b.llm.add(openai("{\"thought\":\"cari\",\"action\":\"tap\",\"node\":1}"));
        b.llm.add(openai("{\"action\":\"done\",\"summary\":\"beres\"}"));
        String out = NativeCore.nativeRun("{\"provider\":\"openai\",\"api_key\":\"K\",\"model\":\"m\"}", "tes", b);
        System.out.println("HASIL: " + out);
        System.out.println("AKSI: " + b.performed);
        System.out.println("EVENT: " + b.events.size() + " ; kursor: " + b.events.stream().filter(e -> e.contains("cursor")).findFirst().orElse("-"));

        Bridge c = new Bridge();
        String err = NativeCore.nativeRun("{\"provider\":\"openai\",\"api_key\":\"K\",\"model\":\"m\"}", "tes", c);
        System.out.println("GALAT JARINGAN: " + err);
        NativeCore.nativeCancel();
        System.out.println("BATAL: ok");
    }
}

class NativeCore {
    static native String nativeRun(String config, String task, Object bridge);
    static native void nativeCancel();
}


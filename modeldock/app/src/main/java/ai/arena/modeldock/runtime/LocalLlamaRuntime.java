package ai.arena.modeldock.runtime;

import android.content.Context;

/** Thin JNI wrapper around the pinned llama.cpp CPU runtime. Calls must be serialized by the owner. */
public final class LocalLlamaRuntime {
    static {
        System.loadLibrary("modeldock_runtime");
    }

    private native void init(String nativeLibraryDirectory);
    private native int load(String modelPath);
    private native int prepare();
    private native String systemInfo();
    private native String benchModel(int promptTokens, int generatedTokens, int parallel, int repetitions);
    private native int processSystemPrompt(String systemPrompt);
    private native int processUserPrompt(String userPrompt, int predictionLength);
    private native String generateNextToken();
    private native void finishGeneration();
    private native void unload();
    private native void shutdown();

    public void initialize(Context context) {
        init(context.getApplicationInfo().nativeLibraryDir);
    }

    /** Loads from an already-open file descriptor without copying a multi-gigabyte GGUF file. */
    public int loadModelFromFd(int fileDescriptor) {
        return load("/proc/self/fd/" + fileDescriptor);
    }

    public int prepareModel() {
        return prepare();
    }

    public String getSystemInfo() {
        return systemInfo();
    }

    public int setSystemPrompt(String prompt) {
        return processSystemPrompt(prompt);
    }

    public int submitPrompt(String prompt, int maxTokens) {
        return processUserPrompt(prompt, maxTokens);
    }

    public String nextToken() {
        return generateNextToken();
    }

    public void finishCurrentGeneration() {
        finishGeneration();
    }

    public void unloadModel() {
        unload();
    }

    public void shutdownRuntime() {
        shutdown();
    }
}

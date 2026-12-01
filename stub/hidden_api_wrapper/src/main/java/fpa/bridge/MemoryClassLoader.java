package fpa.bridge;

import java.nio.ByteBuffer;

import dalvik.system.BaseDexClassLoader;

public class MemoryClassLoader extends BaseDexClassLoader {
    public MemoryClassLoader(ByteBuffer[] dexFiles, ClassLoader parent) {
        super(dexFiles, parent);
    }

    public MemoryClassLoader(ByteBuffer[] dexFiles, String librarySearchPath, ClassLoader parent) {
        super(dexFiles, librarySearchPath, parent);
    }

}

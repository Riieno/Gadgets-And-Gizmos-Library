package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import java.nio.file.Path;
import java.util.function.Consumer;

// Native file dialogs that run off the render thread and report back on the client thread.
public final class FileDialogs{
    private FileDialogs(){}

    // Ask where to save a file; chosen receives null when the player cancels
    public static void save(String title, Path suggested, String pattern, String description, Consumer<Path> chosen){
        var thread = new Thread(() -> {
            String result = null;
            try(var stack = MemoryStack.stackPush()){
                var filters = stack.mallocPointer(1);
                filters.put(stack.UTF8(pattern)).flip();
                result = TinyFileDialogs.tinyfd_saveFileDialog(title, suggested.toAbsolutePath().toString(), filters, description);
            }catch(Throwable err){ LogUtils.getLogger().warn("Could not open the save dialog", err); }
            Path path = result == null || result.isBlank() ? null : Path.of(result);
            Minecraft.getInstance().execute(() -> chosen.accept(path));
        }, "Gadgets & Gizmos file dialog");
        thread.setDaemon(true);
        thread.start();
    }
}

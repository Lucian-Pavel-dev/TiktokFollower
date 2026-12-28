package com.mycompany.tiktok;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class VysorWindows {
    record Window(String title, String handle) {}

    static List<Window> list() {
        User32 desktop = User32.INSTANCE;
        List<Window> windows = new ArrayList<>();
        Map<Integer, Boolean> processes = new HashMap<>();
        boolean success = desktop.EnumWindows((window, data) -> {
            if (!desktop.IsWindowVisible(window)) {
                return true;
            }
            int length = desktop.GetWindowTextLength(window);
            if (length == 0) {
                return true;
            }
            IntByReference pid = new IntByReference();
            desktop.GetWindowThreadProcessId(window, pid);
            if (processes.computeIfAbsent(pid.getValue(), VysorWindows::isVysor)) {
                char[] title = new char[length + 1];
                if (desktop.GetWindowText(window, title, title.length) > 0) {
                    long handle = Pointer.nativeValue(window.getPointer());
                    windows.add(new Window(Native.toString(title), "0x" + Long.toHexString(handle)));
                }
            }
            return true;
        }, null);
        if (!success) {
            throw new IllegalStateException("Windows could not enumerate the desktop.");
        }
        return windows;
    }

    private static boolean isVysor(int pid) {
        Kernel32 kernel = Kernel32.INSTANCE;
        WinNT.HANDLE process = kernel.OpenProcess(WinNT.PROCESS_QUERY_LIMITED_INFORMATION, false, pid);
        if (process == null) {
            return false;
        }
        try {
            char[] path = new char[32768];
            if (!kernel.QueryFullProcessImageName(process, 0, path, new IntByReference(path.length))) {
                return false;
            }
            String executable = Native.toString(path);
            return executable.substring(executable.lastIndexOf('\\') + 1).equalsIgnoreCase("Vysor.exe");
        } finally {
            kernel.CloseHandle(process);
        }
    }
}

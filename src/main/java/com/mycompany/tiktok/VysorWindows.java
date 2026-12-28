package com.mycompany.tiktok;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.RECT;
import com.sun.jna.platform.win32.WinDef.POINT;
import java.awt.Point;
import java.awt.Robot;
import java.awt.event.InputEvent;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class VysorWindows {
    private interface WindowInput extends StdCallLibrary {
        WindowInput INSTANCE = Native.load("user32", WindowInput.class);
        HWND WindowFromPoint(POINT.ByValue point);
        boolean IsIconic(HWND window);
        boolean PostMessageW(HWND window, int message, WPARAM wParam, LPARAM lParam);
    }

    record Window(String title, HWND window, int processId) {
        String handle() {
            return "0x" + Long.toHexString(Pointer.nativeValue(window.getPointer()));
        }

        private boolean available() {
            User32 desktop = User32.INSTANCE;
            IntByReference pid = new IntByReference();
            desktop.GetWindowThreadProcessId(window, pid);
            return pid.getValue() == processId && desktop.IsWindowVisible(window)
                    && !WindowInput.INSTANCE.IsIconic(window);
        }

        boolean isDevice() {
            return !"Vysor".equalsIgnoreCase(title.strip());
        }

        String clickFollow() throws Exception {
            return clickFollow(false) ? "Follow click sent" : "No Follow button found";
        }

        boolean clickFollow(boolean scrollIfMissing) throws Exception {
            User32 desktop = User32.INSTANCE;
            if (!available()) {
                throw new IllegalStateException("Open the selected Vysor window");
            }
            Robot robot = new Robot();
            desktop.SetForegroundWindow(window);
            Thread.sleep(250);
            RECT bounds = new RECT();
            if (!window.equals(desktop.GetForegroundWindow()) || !desktop.GetWindowRect(window, bounds)) {
                throw new IllegalStateException("Could not activate Vysor");
            }
            Point match = FollowDetector.first(robot.createScreenCapture(bounds.toRectangle()));
            if (match == null) {
                if (scrollIfMissing && !Thread.currentThread().isInterrupted() && !scrollDown()) {
                    throw new IllegalStateException("Could not scroll Vysor");
                }
                return false;
            }
            int x = bounds.left + match.x;
            int y = bounds.top + match.y;
            robot.mouseMove(x, y);
            HWND hit = WindowInput.INSTANCE.WindowFromPoint(new POINT.ByValue(x, y));
            if (hit == null || !window.equals(desktop.GetAncestor(hit, 2))
                    || !window.equals(desktop.GetForegroundWindow()) || !available()) {
                throw new IllegalStateException("Vysor window changed");
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            try {
                robot.delay(60);
            } finally {
                robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
            }
            return true;
        }

        boolean scrollDown() {
            User32 desktop = User32.INSTANCE;
            if (!available()) {
                return false;
            }

            HWND[] target = {window};
            desktop.EnumChildWindows(window, (child, data) -> {
                char[] name = new char[64];
                desktop.GetClassName(child, name, name.length);
                if (desktop.IsWindowVisible(child)
                        && "Chrome_RenderWidgetHostHWND".equals(Native.toString(name))) {
                    target[0] = child;
                    return false;
                }
                return true;
            }, null);

            RECT bounds = new RECT();
            if (!desktop.GetWindowRect(target[0], bounds)) {
                return false;
            }
            int x = (bounds.left + bounds.right) / 2;
            int y = (bounds.top + bounds.bottom) / 2;
            // WM_MOUSEWHEEL uses packed screen coordinates and a signed wheel delta.
            int coordinates = (y << 16) | (x & 0xffff);
            int wheelDelta = -120;
            return WindowInput.INSTANCE.PostMessageW(target[0], 0x020A,
                    new WPARAM(wheelDelta << 16), new LPARAM(coordinates));
        }
    }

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
                    windows.add(new Window(Native.toString(title), window, pid.getValue()));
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

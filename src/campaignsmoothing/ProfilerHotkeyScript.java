package campaignsmoothing;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import org.apache.log4j.Logger;
import org.lwjgl.input.Keyboard;

final class ProfilerHotkeyScript implements EveryFrameScript {

    static final int NO_HOTKEY = -1;

    private static final Logger LOG = Logger.getLogger(ProfilerHotkeyScript.class);

    private final ProfilerAccess profiler;
    private final int hotkey;
    private final String outputFolder;
    private boolean hotkeyWasDown;

    ProfilerHotkeyScript(ProfilerAccess profiler, int hotkey, String outputFolder) {
        this.profiler = profiler;
        this.hotkey = isKeyboardKey(hotkey) ? hotkey : NO_HOTKEY;
        if (hotkey >= Keyboard.KEYBOARD_SIZE) {
            LOG.warn("Campaign Smoothing profiler hotkey is off: " + hotkey + " isn't a keyboard key code");
        }
        this.outputFolder = outputFolder;
    }

    @Override
    public boolean isDone() {
        return false;
    }

    @Override
    public boolean runWhilePaused() {
        return true;
    }

    @Override
    public void advance(float amount) {
        boolean hotkeyDown = isHotkeyDown();
        if (hotkeyDown && !hotkeyWasDown) {
            toggleRecording();
        }
        hotkeyWasDown = hotkeyDown;
        String finishedMessage = profiler.takeFinishedMessage();
        if (finishedMessage != null) {
            show(finishedMessage);
        }
    }

    private boolean isHotkeyDown() {
        if (hotkey == NO_HOTKEY) {
            return false;
        }
        boolean control = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
        boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
        return control && shift && Keyboard.isKeyDown(hotkey);
    }

    private void toggleRecording() {
        if (profiler.isRecording()) {
            stopRecording();
            return;
        }
        String failure = profiler.start(outputFolder, enabledMods());
        show(failure == null ? "Campaign Smoothing is recording a frame profile. Press the same keys again to stop"
                + " (it stops by itself after 5 minutes)" : "Campaign Smoothing: " + failure);
    }

    private void stopRecording() {
        String failure = profiler.stop();
        show(failure == null ? "Campaign Smoothing stopped the frame profile and is writing its report"
                : "Campaign Smoothing: " + failure);
    }

    private static boolean isKeyboardKey(int keyCode) {
        return keyCode > 0 && keyCode < Keyboard.KEYBOARD_SIZE;
    }

    private static String enabledMods() {
        StringBuilder mods = new StringBuilder();
        for (ModSpecAPI mod : Global.getSettings().getModManager().getEnabledModsCopy()) {
            mods.append(mod.getName()).append('\t').append(mod.getPath()).append('\n');
        }
        return mods.toString();
    }

    private static void show(String message) {
        LOG.info(message);
        CampaignUIAPI campaignUi = Global.getSector() == null ? null : Global.getSector().getCampaignUI();
        if (campaignUi != null) {
            campaignUi.addMessage(message);
        }
    }
}

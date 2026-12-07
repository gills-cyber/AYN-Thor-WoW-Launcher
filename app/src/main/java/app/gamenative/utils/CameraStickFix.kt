package app.gamenative.utils

import java.io.File
import timber.log.Timber

/**
 * Gives the right stick back to the camera after the world map closes.
 *
 * With the game's own gamepad support on, opening a window such as the map turns the game's
 * gamepad cursor on and its stick camera ("free look") off. Closing the map with a key (the second
 * screen's Map button sends M) sometimes leaves it that way: the right stick then steers a cursor
 * nobody sees instead of the camera, until the mouse moves (clicking R3 twice did that by moving
 * the pointer for a moment).
 *
 * The launcher installs a tiny addon ("ThorCameraFix") that, shortly after the map closes and when
 * no other window that wants the cursor is open, turns the gamepad cursor off and the stick camera
 * back on. It uses the same calls as gamepad addons such as ConsolePort (SetGamePadCursorControl,
 * SetGamePadFreeLook), and it does nothing when the game already did it.
 */
object CameraStickFix {
    const val ADDON = "ThorCameraFix"

    /** Installs or refreshes the addon in [clientDir] (`<game folder>/_forever_`). Never throws. */
    fun prepare(clientDir: File, gameVersion: String?) {
        val addonDir = File(clientDir, "Interface/AddOns/$ADDON")
        runCatching {
            val interfaceVersion = SystemMenuHelper.interfaceVersion(gameVersion) ?: run {
                Timber.w("Camera stick fix: can't read the game version '$gameVersion', not installing the addon")
                return
            }
            if (!addonDir.isDirectory && !addonDir.mkdirs()) error("Can't create ${addonDir.path}")
            SystemMenuHelper.writeIfChanged(File(addonDir, "$ADDON.toc"), toc(interfaceVersion))
            SystemMenuHelper.writeIfChanged(File(addonDir, "$ADDON.lua"), LUA)
        }.onFailure { Timber.w(it, "Camera stick fix: addon install failed") }
    }

    internal fun toc(interfaceVersion: Int) = """
        |## Interface: ${SystemMenuHelper.interfaceList(interfaceVersion)}
        |## Title: Thor Camera Fix
        |## Notes: Gives the right stick back to the camera after the map closes. Installed by the WoW launcher.
        |## Author: AYN Thor WoW Launcher
        |## Version: 1
        |
        |$ADDON.lua
        |""".trimMargin()

    // Every game call is looked up and guarded, so a client without one of them just skips that step.
    internal val LUA = """
        |-- Installed by the WoW launcher: gives the right stick back to the camera after the map closes.
        |local TAG = "|cffffd100Thor Camera Fix:|r "
        |local said = false
        |
        |local function call(name, ...)
        |    local f = _G[name]
        |    if type(f) ~= "function" then return nil end
        |    local ok, result = pcall(f, ...)
        |    if ok then return result end
        |    return nil
        |end
        |
        |local function shown(frame)
        |    return frame ~= nil and type(frame.IsShown) == "function" and frame:IsShown() and true or false
        |end
        |
        |-- True while a window that wants the cursor is still open: then the game's cursor is left alone.
        |local function cursorWanted()
        |    if shown(_G["WorldMapFrame"]) then return true end
        |    if call("SpellIsTargeting") then return true end
        |    if call("IsOptionFrameOpen") then return true end
        |    for _, area in ipairs({ "left", "center", "right", "doublewide", "fullscreen" }) do
        |        if shown(call("GetUIPanel", area)) then return true end
        |    end
        |    if shown(_G["ContainerFrameCombinedBags"]) then return true end
        |    for bag = 0, 5 do
        |        if call("IsBagOpen", bag) then return true end
        |    end
        |    return false
        |end
        |
        |local function restore()
        |    if C_GamePad and type(C_GamePad.IsEnabled) == "function" then
        |        local ok, on = pcall(C_GamePad.IsEnabled)
        |        if ok and not on then return end
        |    end
        |    if cursorWanted() then return end
        |    if not call("IsGamePadCursorControlEnabled") then return end
        |    -- Same check as the game's own windows: never take away a cursor the player turned on by hand.
        |    if type(_G["CanAutoSetGamePadCursorControl"]) == "function" and not call("CanAutoSetGamePadCursorControl", false) then return end
        |    call("SetGamePadCursorControl", false)
        |    -- Only after turning the cursor off here: free look off with the cursor off means the mouse or
        |    -- touch was used last, and that pointer must stay.
        |    if type(_G["IsGamePadFreelookEnabled"]) == "function" and not call("IsGamePadFreelookEnabled") then
        |        call("SetGamePadFreeLook", true)
        |    end
        |    if not said then
        |        said = true
        |        if DEFAULT_CHAT_FRAME then DEFAULT_CHAT_FRAME:AddMessage(TAG .. "gave the right stick back to the camera.") end
        |    end
        |end
        |
        |-- Checked twice: the game may still be closing the map at the first check.
        |local function onMapHidden()
        |    if C_Timer and C_Timer.After then
        |        C_Timer.After(0.2, restore)
        |        C_Timer.After(0.7, restore)
        |    else
        |        restore()
        |    end
        |end
        |
        |local hooked = false
        |local function hookMap()
        |    local map = _G["WorldMapFrame"]
        |    if hooked or not map or type(map.HookScript) ~= "function" then return end
        |    hooked = pcall(map.HookScript, map, "OnHide", onMapHidden)
        |end
        |
        |local events = CreateFrame("Frame")
        |events:RegisterEvent("ADDON_LOADED")
        |events:RegisterEvent("PLAYER_LOGIN")
        |events:SetScript("OnEvent", function()
        |    hookMap()
        |    if hooked then events:UnregisterAllEvents() end
        |end)
        |hookMap()
        |""".trimMargin()
}

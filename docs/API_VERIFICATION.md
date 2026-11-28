# API verification (Minecraft 26.2, Fabric)
The client layer could not be compiled in the authoring environment (no access to the Fabric/Mojang Maven repositories). API shapes were copied from working 26.2 reference mods where possible.

## Verified against reference mods (by reading their source)
Loom 1.18.2 / Loader 0.19.5 / Fabric API 0.161.0+26.2 / Java 25 build setup; unobfuscated Mojang names (no mappings, no refmap);
`GuiGraphicsExtractor`, `Screen.extractRenderState`, `AbstractButton.extractContents/onPress(InputWithModifiers)`, `AbstractSliderButton`, `EditBox`,
`Minecraft.setScreenAndShow`, `mc.gui.screen()`, `KeyMappingHelper.registerKeyMapping`, `HudElementRegistry.addLast`, Camera/Entity/LivingEntity/MouseHandler mixin targets.

## ASSUMED (most likely compile/runtime risks)
- `ClientLevel.players()`, `Entity.getUUID()/getName()/getX/Y/Z`, `getYRot/getXRot` (PlayerLookup)
- `Options.fov()` + `OptionInstance.get/set` (reflection, FovBridge) - failure disables FOV control only
- WorldClock reflection (ClockBridge) - based on a 26.3-era source; failure disables time override only (shown in World page)
- `Level.getRainLevel(F)F` / `getThunderLevel(F)F` mixin (`require=0`; a miss disables weather only)
- HUD callback signature `(GuiGraphicsExtractor, DeltaTracker)`, `GuiGraphicsExtractor.guiWidth()/centeredText`, `Minecraft.font`
- `KeyMapping.Category.register`, `InputConstants.KEY_F7..F10`, `AbstractButton.isHovered()`, `EditBox.getX/getY/getValue/setResponder/setMaxLength`
Expect a few compile fixes on first build; each is a one-line change.

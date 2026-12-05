# OCL Universal Migration Plan

Generated: 2026-12-04T17:27:22.587137+00:00

## Current project

- Configured Mixin classes: 47
- Mixin source files: 48
- Detected loaders: Fabric
- Minecraft version: 1.21.4

## Migration architecture

1. Move loader-independent logic into OCL Core.
2. Keep Minecraft imports out of Core.
3. Create loader-specific bootstrap adapters.
4. Create version-specific Minecraft adapters.
5. Replace event-oriented Mixins with loader events.
6. Retain or redesign rendering hooks individually.
7. Test every supported Minecraft/loader combination.

## Mixin review

### src\main\resources\oclclient.extra.mixins.json

- Required: False
- Compatibility: JAVA_21

- `dev.ocl.client.mixin.extra.ClientPlayNetworkHandlerMixin` (client)
- `dev.ocl.client.mixin.extra.HandledScreenMixin` (client)
- `dev.ocl.client.mixin.extra.TextVisitFactoryMixin` (client)
- `dev.ocl.client.mixin.extra.ChatHudMixin` (client)
- `dev.ocl.client.mixin.extra.SplashOverlayMixin` (client)
- `dev.ocl.client.mixin.extra.ChatScreenMixin` (client)
- `dev.ocl.client.mixin.extra.OverlayTextureMixin` (client)
- `dev.ocl.client.mixin.extra.MinecraftClientAccessor` (client)
- `dev.ocl.client.mixin.extra.HandledScreenAccessor` (client)
- `dev.ocl.client.mixin.extra.ItemStackMixin` (client)
- `dev.ocl.client.mixin.extra.AbstractClientPlayerEntityMixin` (client)
- `dev.ocl.client.mixin.extra.EquipmentRendererMixin` (client)
- `dev.ocl.client.mixin.extra.ArmorFeatureRendererMixin` (client)
- `dev.ocl.client.mixin.extra.SimpleOptionAccessor` (client)
- `dev.ocl.client.mixin.extra.GameRendererNightVisionMixin` (client)
- `dev.ocl.client.mixin.extra.ModelMixin` (client)
- `dev.ocl.client.mixin.extra.GameRendererFrameMixin` (client)
- `dev.ocl.client.mixin.extra.ClientPlayerEntityMixin` (client)
- `dev.ocl.client.mixin.extra.ClientPlayerInteractionManagerMixin` (client)
- `dev.ocl.client.mixin.extra.PlayerEntityRenderStateMixin` (client)
- `dev.ocl.client.mixin.extra.PlayerEntityRendererMixin` (client)
- `dev.ocl.client.mixin.extra.OptimizationEntityMixin` (client)
- `dev.ocl.client.mixin.extra.OptimizationBlockEntityMixin` (client)
- `dev.ocl.client.mixin.extra.OptimizationSignTextMixin` (client)
- `dev.ocl.client.mixin.extra.OptimizationParticleMixin` (client)
- `dev.ocl.client.mixin.extra.HitShiftAttackMixin` (client)
- `dev.ocl.client.mixin.extra.PvpSafeCommandMixin` (client)
- `dev.ocl.client.mixin.extra.StreamerPasswordMixin` (client)
- `dev.ocl.client.mixin.extra.TrapAlertSoundMixin` (client)
- `dev.ocl.client.mixin.extra.GlintDrawMixin` (client)
- `dev.ocl.client.mixin.extra.DrawContextGlintMixin` (client)
- `dev.ocl.client.mixin.extra.HeldItemGlintMixin` (client)
- `dev.ocl.client.mixin.extra.ScreenDimMixin` (client)
- `dev.ocl.client.mixin.extra.ClickableWidgetAlphaMixin` (client)
- `dev.ocl.client.mixin.extra.HandledScreenFadeMixin` (client)
- `dev.ocl.client.mixin.extra.SoundVolumeMixin` (client)
- `dev.ocl.client.mixin.extra.SoundManagerPlayMixin` (client)
- `dev.ocl.client.mixin.extra.ShieldCosmeticMixin` (client)
- `dev.ocl.client.mixin.extra.KeySoundMixin` (client)
- `dev.ocl.client.mixin.extra.MouseClickSoundMixin` (client)

### src\main\resources\oclclient.mixins.json

- Required: True
- Compatibility: JAVA_21

- `dev.ocl.client.mixin.HeldItemRendererMixin` (client)
- `dev.ocl.client.mixin.GameRendererMixin` (client)
- `dev.ocl.client.mixin.MouseMixin` (client)
- `dev.ocl.client.mixin.EntityMixin` (client)
- `dev.ocl.client.mixin.CameraMixin` (client)
- `dev.ocl.client.mixin.InGameOverlayRendererMixin` (client)
- `dev.ocl.client.mixin.InGameHudMixin` (client)

## Important limitations

- This tool does not automatically rewrite Mixins.
- Reflection does not replace arbitrary bytecode hooks.
- Minecraft versions are not binary compatible.
- Loader metadata and entrypoints differ.
- A universal installer can distribute compatible runtime builds.
- A single directly loadable JAR is not guaranteed.

## Recommended distribution

One OCL Universal download containing the appropriate
loader/version runtime components.

The common Core should remain loader-independent.

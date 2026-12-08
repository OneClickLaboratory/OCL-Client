Сюда кладутся файлы, которые для 1.21.11 должны отличаться от src/main.
java/...      — файл с тем же путём, что в src/main/java, подменяет его (например dev/ocl/client/module/render/HitBoxModule.java)
resources/... — то же для ресурсов (например oclclient.extra.mixins.json, если набор миксинов другой)
Новые файлы (которых нет в src/main) просто добавляются в сборку.

=== Что лежит здесь для 1.21.11 ===
util/Compat.java       — GUI-матрицы (Matrix3x2fStack), drawTexture(RenderPipeline), ввод (Click/KeyInput/CharInput),
                         KeyBinding.Category, ClickEvent/HoverEvent-записи, звук, getEntityPos/getEntityWorld, скриншот, выход из мира.
util/WorldCompat.java  — 3D-рендер мира. СЕЙЧАС ЗАГЛУШКИ (3D-оверлеи на 1.21.11 ничего не рисуют, но модули не падают).
gui/OclScreen.java     — мост: новые Click/KeyInput/CharInput -> старые mouseClicked(double,double,int) и т.д. в экранах мода.
module/render/CustomSkyboxModule.java — скайбокс отключён (заглушка).
mixin/extra/ChatScreenMixin.java       — без перехвата ПКМ по координатам.
mixin/extra/HandledScreenFadeMixin.java — пустой (прозрачность окна инвентаря отключена).
mixin/extra/KeySoundMixin.java, MouseClickSoundMixin.java — новые сигнатуры onKey/onMouseButton.
resources/assets/oclclient/lang/en_us.json — ключ категории key.category.oclclient.main.

Публичные сигнатуры Compat/WorldCompat/OclScreen в src/main и здесь ДОЛЖНЫ совпадать.

=== Косметика / броня на 1.21.11 (добавлено) ===
mixin/extra/PlayerEntityRendererMixin.java      — дескриптор updateRenderState(PlayerLikeEntity,...): метка «это я» снова ставится
mixin/extra/AbstractClientPlayerEntityMixin.java — getSkin() + новый SkinTextures (плащ/скин)
mixin/extra/ArmorFeatureRendererMixin.java      — render(..., OrderedRenderCommandQueue, ...): скрыть / прозрачность / Fake Trim
mixin/extra/EquipmentRendererMixin.java         — Fake Trim, armorTranslucent вместо armorCutoutNoCull, альфа в getDyeColor
mixin/extra/ShieldCosmeticMixin.java + cosmetics/ShieldDraw.java — щит через очередь команд
cosmetics/BandanaFeatureRenderer.java           — бандана через submitModelPart
cosmetics/BackToolsFeatureRenderer.java         — заглушка (не портировано)

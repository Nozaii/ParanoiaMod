stonecutter active "1.21.11"

// src/ is written for 1.21.11. Renames that only move or rename an API are listed here and applied to the
// whole source when building another version; real behaviour differences use //? if blocks in the code.

/** GPU API packages: com.mojang.blaze3d up to 26.2, com.mojang.renderpearl.api from 26.3. */
class Names(val rp: Boolean) {
    val pipe = if (rp) "com.mojang.renderpearl.api.pipeline" else "com.mojang.blaze3d.pipeline"
    val cmp = if (rp) "com.mojang.renderpearl.api.pipeline.CompareOp" else "com.mojang.blaze3d.platform.CompareOp"
    val topo = if (rp) "com.mojang.renderpearl.api.pipeline.PrimitiveTopology" else "com.mojang.blaze3d.PrimitiveTopology"
    val fmt = if (rp) "com.mojang.renderpearl.api.GpuFormat" else "com.mojang.blaze3d.GpuFormat"
    val uniformType = if (rp) "com.mojang.renderpearl.api.pipeline.UniformType" else "com.mojang.blaze3d.shaders.UniformType"
    val buffers = if (rp) "com.mojang.renderpearl.api.buffers" else "com.mojang.blaze3d.buffers"
}

/** Whole-word renames (classes, imports, fields, methods with an unambiguous name). */
fun renames262(n: Names) = listOf(
    "net.minecraft.client.GuiMessage" to "net.minecraft.client.multiplayer.chat.GuiMessage",
    "net.minecraft.client.gui.render.state.pip" to "net.minecraft.client.renderer.state.gui.pip",
    "net.minecraft.client.gui.render.state" to "net.minecraft.client.renderer.state.gui",
    "net.minecraft.client.renderer.block.model.BakedQuad" to "net.minecraft.client.resources.model.geometry.BakedQuad",
    "net.minecraft.client.renderer.state.CameraRenderState" to "net.minecraft.client.renderer.state.level.CameraRenderState",
    "net.minecraft.client.renderer.state.LevelRenderState" to "net.minecraft.client.renderer.state.level.LevelRenderState",
    "net.minecraft.client.renderer.state.SkyRenderState" to "net.minecraft.client.renderer.state.level.SkyRenderState",
    "import net.minecraft.client.renderer.MultiBufferSource" to "import gg.aurora.render.MultiBufferSource",
    "net.minecraft.client.gui.components.PlayerFaceRenderer" to "net.minecraft.client.gui.components.PlayerFaceExtractor",
    "PlayerFaceRenderer.draw" to "PlayerFaceExtractor.extractRenderState",
    "client.keybinding.v1" to "client.keymapping.v1",
    "KeyBindingHelper" to "KeyMappingHelper",
    "registerKeyBinding(" to "registerKeyMapping(",
    "ClientCommandManager" to "ClientCommands",
    "TooltipComponentCallback" to "ClientTooltipComponentCallback",
    "v1.world.WorldRenderEvents.END_MAIN" to "v1.level.LevelRenderEvents.END_MAIN",
    "v1.world.WorldRenderEvents.AFTER_ENTITIES" to "v1.level.LevelRenderEvents.COLLECT_SUBMITS",
    "ctx.matrices()" to "ctx.poseStack()",
    "ctx.consumers()" to "new gg.aurora.render.MultiBufferSource.BufferSource(ctx.submitNodeCollector())",
    "gameRenderer.getMainCamera()" to "gameRenderer.mainCamera()",
    "gui.getChat()" to "gui.hud.getChat()",
    ".addMessage(" to ".addClientSystemMessage(",
    "GuiGraphics" to "GuiGraphicsExtractor",
    "RenderTypes.entityCutoutNoCull(" to "RenderTypes.entityCutout(",
    "OptionalInt.empty()" to "Optional.empty()",
    "import java.util.OptionalInt;" to "import java.util.Optional;",
    "import com.mojang.blaze3d.platform.DepthTestFunction;" to "",
    "DefaultVertexFormat.NEW_ENTITY" to "DefaultVertexFormat.ENTITY",
    ".level.random." to ".level.getRandom().",
    "isSingleplayer()" to "hasSingleplayerServer()",
    "new OptionsScreen(this, minecraft.options)" to (if (n.rp) "new OptionsScreen(this, minecraft.options)" else "new OptionsScreen(this, minecraft.options, false)"),
    "EntityType.PLAYER" to "net.minecraft.world.entity.EntityTypes.PLAYER",
    "deferredScoreboard.render(" to "deferredScoreboard.extractRenderState(",
    "deferredBossBar.render(" to "deferredBossBar.extractRenderState(",
    "bossBarElement.render(" to "bossBarElement.extractRenderState(",
    "gui.getBossOverlay()" to "gui.hud.getBossOverlay()",
    "old.render(g, d)" to "old.extractRenderState(g, d)",
    "ScreenEvents.afterRender(" to "ScreenEvents.afterExtract(",
    "Screens.getButtons(" to "Screens.getWidgets(",
    "GpuBuffer.MappedView v = dev.createCommandEncoder().mapBuffer(ring.currentBuffer(), false, true)" to "${n.buffers}.GpuBufferSlice.MappedView v = ring.currentBuffer().map(false, true)",
    "RenderSystem.getDevice().getRenderer()" to "RenderSystem.getDevice().getDeviceInfo().name()",
    "RenderSystem.getDevice().getVendor()" to "RenderSystem.getDevice().getDeviceInfo().vendorName()",
    "renderer.incrementFrameNumber();" to "renderer.endFrame();",
    "renderer.render(((gg.aurora.mixin.GameRendererAccessor) mc.gameRenderer).aurora\$fogRenderer().getBuffer(FogRenderer.FogMode.NONE));" to "renderer.render();",
    "LivingEntityFeatureRendererRegistrationCallback" to "LivingEntityRenderLayerRegistrationCallback",
    "public void renderImage(" to "public void extractImage(",
    "public void renderText(" to "public void extractText(",
    "Gui.getMobEffectSprite(" to "net.minecraft.client.gui.Hud.getMobEffectSprite(",
    "gui.setOverlayMessage(" to "gui.hud.setOverlayMessage(",
    "mc.getOverlay()" to "mc.gui.overlay()",
    "level.getDayTime()" to "level.getDefaultClockTime()",
    "mc.getWindow().updateVsync(mc.options.enableVsync().get());" to "",
    "Items.PURPLE_SHULKER_BOX" to "Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.PURPLE)",
    "net.minecraft.world.level.block.ShulkerBoxBlock.getBlockByColor(color).asItem()" to "net.minecraft.world.item.Items.DYED_SHULKER_BOX.pick(color)",
    // mixin targets (26.2: HUD drawing moved from Gui to Hud, screen overlays are submitted)
    "@Mixin(Gui.class)" to "@Mixin(net.minecraft.client.gui.Hud.class)",
    "\"renderTextureOverlay\"" to "\"extractTextureOverlay\"",
    "\"renderVignette\"" to "\"extractVignette\"",
    "\"renderEffects\"" to "\"extractEffects\"",
    "\"renderCrosshair\"" to "\"extractCrosshair\"",
    "\"renderScrollbar\"" to "\"extractScrollbar\"",
    "\"renderFire\"" to "\"submitFire\"",
    "\"renderWater\"" to "\"submitWater\"",
    "method = \"getDayTime\"" to "method = \"getDefaultClockTime\"",
    "Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V" to "Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
    "CrumblingOverlay crumbling, CallbackInfoReturnable<Object> cir" to "CrumblingOverlay crumbling, boolean extraFlag, CallbackInfoReturnable<Object> cir",
    "GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V" to "GuiRenderer;render()V",
    // same package moves, in descriptor (slash) form for mixin targets
    "net/minecraft/client/renderer/state/CameraRenderState" to "net/minecraft/client/renderer/state/level/CameraRenderState",
    "net/minecraft/client/renderer/state/LevelRenderState" to "net/minecraft/client/renderer/state/level/LevelRenderState",
    "net/minecraft/client/renderer/state/SkyRenderState" to "net/minecraft/client/renderer/state/level/SkyRenderState",
    "net/minecraft/client/gui/render/state/" to "net/minecraft/client/renderer/state/gui/",
    "net/minecraft/client/renderer/block/model/BakedQuad" to "net/minecraft/client/resources/model/geometry/BakedQuad",
    "MultiBufferSource buffers" to "net.minecraft.client.renderer.SubmitNodeCollector buffers",
    "((MinecraftAccessor) mc).aurora\$setMainRenderTarget(" to "((gg.aurora.mixin.GameRendererAccessor) mc.gameRenderer).aurora\$setMainRenderTarget(",
)

/** Regex renames: (pattern, replacement, reverse pattern, reverse replacement). */
val MC = """(mc|minecraft|this\.minecraft|Minecraft\.getInstance\(\)|mc\(\))"""
fun regex262(n: Names) = listOf(
    listOf("""\b$MC\.options\.hideGui = ([^;]+);""", "if ($1.gui.hud.isHidden() != ($2)) $1.gui.hud.toggle();",
        """\bif \($MC\.gui\.hud\.isHidden\(\) != \(([^;]+)\)\) \1\.gui\.hud\.toggle\(\);""", "$1.options.hideGui = $2;"),
    listOf("""\b$MC\.options\.hideGui\b""", "$1.gui.hud.isHidden()", """\b$MC\.gui\.hud\.isHidden\(\)""", "$1.options.hideGui"),
    listOf("""\b$MC\.screen\b(?!\s*\()""", "$1.gui.screen()", """\b$MC\.gui\.screen\(\)""", "$1.screen"),
    listOf("""\b$MC\.setScreen\(""", "$1.gui.setScreen(", """\b$MC\.gui\.setScreen\(""", "$1.setScreen("),
    listOf("""\b$MC\.getMainRenderTarget\(\)""", "$1.gameRenderer.mainRenderTarget()", """\b$MC\.gameRenderer\.mainRenderTarget\(\)""", "$1.getMainRenderTarget()"),
    // Screen / widget overrides: render -> extract
    // (these consume the GuiGraphics token, so they write the new class name themselves)
    listOf("""void render\((?:net\.minecraft\.client\.gui\.)?GuiGraphics (\w+, int \w+, int \w+, float \w+)\)""", "void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor $1)", """void extractRenderState\(net\.minecraft\.client\.gui\.GuiGraphicsExtractor (\w+, int \w+, int \w+, float \w+)\)""", "void render(GuiGraphics $1)"),
    listOf("""void renderWidget\(GuiGraphics """, "void extractWidgetRenderState(GuiGraphicsExtractor ", """void extractWidgetRenderState\(GuiGraphicsExtractor """, "void renderWidget(GuiGraphics "),
    listOf("""void renderBackground\(GuiGraphics """, "void extractBackground(GuiGraphicsExtractor ", """void extractBackground\(GuiGraphicsExtractor """, "void renderBackground(GuiGraphics "),
    listOf("""\bsuper\.render\((\w+, \w+, \w+, \w+)\)""", "super.extractRenderState($1)", """\bsuper\.extractRenderState\((\w+, \w+, \w+, \w+)\)""", "super.render($1)"),
    listOf("""\bsuper\.renderBackground\(""", "super.extractBackground(", """\bsuper\.extractBackground\(""", "super.renderBackground("),
    listOf("""\brender(Blurred|Menu|Transparent)Background\(""", "extract$1Background(", """\bextract(Blurred|Menu|Transparent)Background\(""", "render$1Background("),
    listOf("""\brenderWithTooltipAndSubtitles\(""", "extractRenderStateWithTooltipAndSubtitles(", """\bextractRenderStateWithTooltipAndSubtitles\(""", "renderWithTooltipAndSubtitles("),
    // GuiGraphics drawing calls (every GuiGraphics in this mod is named g / gg2)
    listOf("""\b(g|gg2)\.drawString\(""", "$1.text(", """\b(g|gg2)\.text\(""", "$1.drawString("),
    listOf("""\b(g|gg2)\.drawCenteredString\(""", "$1.centeredText(", """\b(g|gg2)\.centeredText\(""", "$1.drawCenteredString("),
    listOf("""\b(g|gg2)\.renderItemDecorations\(""", "$1.itemDecorations(", """\b(g|gg2)\.itemDecorations\(""", "$1.renderItemDecorations("),
    listOf("""\b(g|gg2)\.renderFakeItem\(""", "$1.fakeItem(", """\b(g|gg2)\.fakeItem\(""", "$1.renderFakeItem("),
    listOf("""\b(g|gg2)\.renderItem\(""", "$1.item(", """\b(g|gg2)\.item\(""", "$1.renderItem("),
    listOf("""\bg\.submitEntityRenderState\(""", "g.entity(", """\bg\.entity\(""", "g.submitEntityRenderState("),
    // GPU (blaze3d 26.2): pipelines are described by bind groups and explicit color / depth states; depth is reversed
    listOf("""\.withDepthWrite\((\w+)\)(\s*)\.withDepthTestFunction\([\w.]*NO_DEPTH_TEST\)""", ".withDepthStencilState(new ${n.pipe}.DepthStencilState(${n.cmp}.ALWAYS_PASS, $1))",
        """\.withDepthStencilState\(new com\.mojang\.blaze3d\.pipeline\.DepthStencilState\(com\.mojang\.blaze3d\.platform\.CompareOp\.ALWAYS_PASS, (\w+)\)\)""", ".withDepthWrite($1).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)"),
    listOf("""\.withDepthWrite\((\w+)\)(?!\s*\.withDepthTestFunction)""", ".withDepthStencilState(new ${n.pipe}.DepthStencilState(${n.cmp}.GREATER_THAN_OR_EQUAL, $1))",
        """\.withDepthStencilState\(new com\.mojang\.blaze3d\.pipeline\.DepthStencilState\(com\.mojang\.blaze3d\.platform\.CompareOp\.GREATER_THAN_OR_EQUAL, (\w+)\)\)""", ".withDepthWrite($1)"),
    listOf("""\.withSampler\("Sampler([0-2])"\)""", ".withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.SAMPLER$1)",
        """\.withBindGroupLayout\(net\.minecraft\.client\.renderer\.BindGroupLayouts\.SAMPLER([0-2])\)""", """.withSampler("Sampler$1")"""),
    listOf("""\.withSampler\((?!"Sampler[0-2]")([^)]+)\)""", if (n.rp) ".withBindGroupLayout(${n.pipe}.BindGroupLayout.builder().withUniform($1, ${n.pipe}.UniformType.COMBINED_IMAGE_SAMPLER).build())" else ".withBindGroupLayout(${n.pipe}.BindGroupLayout.builder().withSampler($1).build())",
        """\.withBindGroupLayout\(com\.mojang\.blaze3d\.pipeline\.BindGroupLayout\.builder\(\)\.withSampler\(([^)]+)\)\.build\(\)\)""", ".withSampler($1)"),
    listOf("""\.withUniform\(([^,()]+), (?:[\w.]*\.)?UniformType\.(\w+)\)""", ".withBindGroupLayout(${n.pipe}.BindGroupLayout.builder().withUniform($1, ${n.uniformType}.$2).build())",
        """\.withBindGroupLayout\(com\.mojang\.blaze3d\.pipeline\.BindGroupLayout\.builder\(\)\.withUniform\(([^,()]+), ([\w.]+)\)\.build\(\)\)""", ".withUniform($1, $2)"),
    listOf("""\.withBlend\(([\w.]+)\)""", ".withColorTargetState(new ${n.pipe}.ColorTargetState($1))",
        """\.withColorTargetState\(new com\.mojang\.blaze3d\.pipeline\.ColorTargetState\(([\w.]+)\)\)""", ".withBlend($1)"),
    listOf("""\.withoutBlend\(\)""", ".withColorTargetState(${n.pipe}.ColorTargetState.DEFAULT)",
        """\.withColorTargetState\(com\.mojang\.blaze3d\.pipeline\.ColorTargetState\.DEFAULT\)""", ".withoutBlend()"),
    listOf("""\.withVertexFormat\(DefaultVertexFormat\.EMPTY, VertexFormat\.Mode\.(\w+)\)""", ".withPrimitiveTopology(${n.topo}.$1)",
        """\.withPrimitiveTopology\(com\.mojang\.blaze3d\.PrimitiveTopology\.(\w+)\)(?!\.)""", ".withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.$1)"),
    listOf("""\.withVertexFormat\(DefaultVertexFormat\.NEW_ENTITY, VertexFormat\.Mode\.(\w+)\)""", ".withVertexBinding(0, DefaultVertexFormat.ENTITY).withPrimitiveTopology(${n.topo}.$1)",
        """\.withVertexBinding\(0, DefaultVertexFormat\.ENTITY\)\.withPrimitiveTopology\(com\.mojang\.blaze3d\.PrimitiveTopology\.(\w+)\)""", ".withVertexFormat(DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.$1)"),
    listOf("""\.withVertexFormat\((?!DefaultVertexFormat\.(?:EMPTY|NEW_ENTITY))([\w.]+), VertexFormat\.Mode\.(\w+)\)""", ".withVertexBinding(0, $1).withPrimitiveTopology(${n.topo}.$2)",
        """\.withVertexBinding\(0, ([\w.]+)\)\.withPrimitiveTopology\(com\.mojang\.blaze3d\.PrimitiveTopology\.(\w+)\)""", ".withVertexFormat($1, VertexFormat.Mode.$2)"),
    // TextureTarget: 26.2 adds the color format; 26.3 takes color and depth formats (null = no depth)
    listOf("""\bnew ([\w.]*TextureTarget)\(([^;]*?), true\)""", if (n.rp) "new $1($2, ${n.fmt}.RGBA8_UNORM, ${n.fmt}.D32_FLOAT)" else "new $1($2, true, ${n.fmt}.RGBA8_UNORM)",
        """\bnew ([\w.]*TextureTarget)\(([^;]*?), [\w.]+RGBA8_UNORM, [\w.]+D32_FLOAT\)""", "new $1($2, true)"),
    listOf("""\bnew ([\w.]*TextureTarget)\(([^;]*?), false\)""", if (n.rp) "new $1($2, ${n.fmt}.RGBA8_UNORM, null)" else "new $1($2, false, ${n.fmt}.RGBA8_UNORM)",
        """\bnew ([\w.]*TextureTarget)\(([^;]*?), [\w.]+RGBA8_UNORM, null\)""", "new $1($2, false)"),
    listOf("""clearColorAndDepthTextures\(([^,]+), 0, ([^,]+), 1\.0\)""", "clearColorAndDepthTextures($1, new org.joml.Vector4f(0), $2, com.mojang.blaze3d.systems.RenderSystem.DEFAULT_DEPTH_CLEAR_VALUE)",
        """clearColorAndDepthTextures\(([^,]+), new org\.joml\.Vector4f\(0\), ([^,]+), com\.mojang\.blaze3d\.systems\.RenderSystem\.DEFAULT_DEPTH_CLEAR_VALUE\)""", "clearColorAndDepthTextures($1, 0, $2, 1.0)"),
    listOf("""new GuiRenderer\(state, mc\.renderBuffers\(\)\.bufferSource\(\), mc\.gameRenderer\.getSubmitNodeStorage\(\),\s*mc\.gameRenderer\.getFeatureRenderDispatcher\(\), """,
        "new GuiRenderer(state, mc.gameRenderer.featureRenderDispatcher(), ",
        """new GuiRenderer\(state, mc\.gameRenderer\.featureRenderDispatcher\(\), """,
        "new GuiRenderer(state, mc.renderBuffers().bufferSource(), mc.gameRenderer.getSubmitNodeStorage(), mc.gameRenderer.getFeatureRenderDispatcher(), "),
    // GameRenderer.getFov(camera, pt, true) is gone; the camera keeps the world FOV
    listOf("""\(\((?:gg\.aurora\.mixin\.)?GameRendererAccessor\) mc\.gameRenderer\)\.aurora\${'$'}getFov\((\w+), [^,]+, true\)""", "$1.getFov()",
        """\b(cam|camera)\.getFov\(\)""", "((GameRendererAccessor) mc.gameRenderer).aurora\$getFov($1, 1f, true)"),
    listOf("""\brp\.draw\(0, 3\)""", "rp.draw(3, 1, 0, 0)", """\brp\.draw\(3, 1, 0, 0\)""", "rp.draw(0, 3)"),
)

/** 26.3: the GPU API moved to com.mojang.renderpearl.api, GLFW was replaced by SDL. */
val renames263 = listOf(
    "com.mojang.blaze3d.pipeline.RenderPipeline" to "com.mojang.renderpearl.api.pipeline.RenderPipeline",
    "com.mojang.blaze3d.pipeline.BlendFunction" to "com.mojang.renderpearl.api.pipeline.BlendFunction",
    "com.mojang.blaze3d.buffers.GpuBuffer" to "com.mojang.renderpearl.api.buffers.GpuBuffer",
    "com.mojang.blaze3d.textures." to "com.mojang.renderpearl.api.textures.",
    "com.mojang.blaze3d.systems.RenderPass" to "com.mojang.renderpearl.api.commands.RenderPass",
    "com.mojang.blaze3d.shaders.UniformType" to "com.mojang.renderpearl.api.pipeline.UniformType",
    "import com.mojang.blaze3d.vertex.VertexFormat;" to "import com.mojang.renderpearl.api.vertex.VertexFormat;",
    "import org.lwjgl.glfw.GLFW;" to "import com.mojang.blaze3d.platform.InputConstants;",
    "ItemInHandRenderer" to "FirstPersonHandsAndItemsRenderer",
    "mc.gameRenderer.displayItemActivation(" to "mc.player.displayItemActivation(",
    "minecraft.getVanillaPackResources()" to "minecraft.getVanillaPackResources().fullResources()",
    "int r = Minecraft.getInstance().getWindow().getRefreshRate();" to "int r = (int) Minecraft.getInstance().getWindow().getActiveVideoMode().getRefreshRate();",
    "p.swinging" to "p.isSwinging()",
    // mixin targets
    "\"getCurrentSwingDuration\"" to "\"getModifiedSwingDuration\"",
    "renderLevel(Lnet/minecraft/client/DeltaTracker;)V\"" to "renderLevel()V\"",
    "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V" to "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V",
    "aurora\$totemScaleHead(PoseStack pose" to "aurora\$totemScaleHead(net.minecraft.client.renderer.state.level.PlayerRenderState player, PoseStack pose",
    "aurora\$totemScaleTail(PoseStack pose" to "aurora\$totemScaleTail(net.minecraft.client.renderer.state.level.PlayerRenderState player, PoseStack pose",
    "@Override public VertexConsumer setLineWidth(float w) { return this; }" to "@Override public VertexConsumer setLineWidth(float w) { return this; } @Override public VertexConsumer setUv3(float u, float v) { return this; }",
    "RenderTypes.textBackgroundSeeThrough()" to "RenderTypes.textSeeThrough(net.minecraft.resources.Identifier.withDefaultNamespace(\"textures/misc/white.png\"))",
    "}, url, true)" to "}, java.net.URI.create(url), true)",
    "mc.player.swing(InteractionHand.MAIN_HAND)" to "mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false)",
    // submitModel lost its trailing crumbling overlay (the sprite argument became a UV mapping)
    ", col, null, 0, null)" to ", col, null, 0)",
    ", (a << 24) | tint, null, 0, null)" to ", (a << 24) | tint, null, 0)",
    "InputConstants.Type.KEYSYM" to "InputConstants.Type.KEYBOARD",
)

/** GLFW key names that differ in InputConstants (SDL scancodes). */
val keys263 = mapOf("ENTER" to "RETURN", "KP_ENTER" to "NUMPADENTER", "RIGHT_SHIFT" to "RSHIFT", "LEFT_SHIFT" to "LSHIFT",
    "LEFT_CONTROL" to "LCONTROL", "RIGHT_CONTROL" to "RCONTROL", "LEFT_ALT" to "LALT", "RIGHT_ALT" to "RALT",
    "PAGE_UP" to "PAGEUP", "PAGE_DOWN" to "PAGEDOWN", "CAPS_LOCK" to "CAPSLOCK", "RIGHT_BRACKET" to "RBRACKET",
    "LEFT_BRACKET" to "LBRACKET", "GRAVE_ACCENT" to "GRAVE", "EQUAL" to "EQUALS")
val regex263 = keys263.map { (g, k) ->
    listOf("""(?:org\.lwjgl\.glfw\.)?GLFW\.GLFW_KEY_$g\b""", "com.mojang.blaze3d.platform.InputConstants.KEY_$k", """InputConstants\.KEY_$k\b""", "GLFW.GLFW_KEY_$g")
} + listOf(
    listOf("""(?:org\.lwjgl\.glfw\.)?GLFW\.GLFW_(KEY|MOD|MOUSE_BUTTON)_(?!(?:${keys263.keys.joinToString("|")})\b)(\w+)""", "com.mojang.blaze3d.platform.InputConstants.$1_$2",
        """com\.mojang\.blaze3d\.platform\.InputConstants\.(KEY|MOD|MOUSE_BUTTON)_(\w+)""", "GLFW.GLFW_$1_$2"),
    listOf("""InputConstants\.isKeyDown\((?:[^,()]|\([^()]*\))+,\s*""", "InputConstants.isKeyDown(", """InputConstants\.isKeyDown\((?=\w)""", "InputConstants.isKeyDown(window, "),
    listOf("""\.mulPose\((rot\)|q\)|ROTQ\.|(?:com\.mojang\.math\.)?Axis\.)""", ".rotate($1", """\.rotate\((rot\)|q\)|ROTQ\.|(?:com\.mojang\.math\.)?Axis\.)""", ".mulPose($1"),
    // render passes take a compiled pipeline; textures are bound as uniforms
    listOf("""\brp\.setPipeline\(([^;]+)\);""", "rp.setPipeline(com.mojang.blaze3d.systems.RenderSystem.getCompiledPipeline($1)); com.mojang.blaze3d.systems.RenderSystem.bindDefaultUniforms(rp);",
        """\brp\.setPipeline\(com\.mojang\.blaze3d\.systems\.RenderSystem\.getCompiledPipeline\(([^;]+)\)\); com\.mojang\.blaze3d\.systems\.RenderSystem\.bindDefaultUniforms\(rp\);""", "rp.setPipeline($1);"),
    listOf("""(?:net\.minecraft\.util\.)?Util\.getPlatform\(\)\.openPath\(""", "com.mojang.blaze3d.Blaze3D.openPath(", """com\.mojang\.blaze3d\.Blaze3D\.openPath\(""", "Util.getPlatform().openPath("),
    listOf("""(?:net\.minecraft\.util\.)?Util\.getPlatform\(\)\.openUri\(([^;]+)\);""", "com.mojang.blaze3d.Blaze3D.openUri(java.net.URI.create($1));",
        """com\.mojang\.blaze3d\.Blaze3D\.openUri\(java\.net\.URI\.create\(([^;]+)\)\);""", "Util.getPlatform().openUri($1);"),
    listOf("""org\.lwjgl\.glfw\.GLFW\.glfwSetCursorPos\(([^,]+), ([^,]+), ([^;]+)\);""", "org.lwjgl.sdl.SDLMouse.SDL_WarpMouseInWindow($1, (float) ($2), (float) ($3));",
        """org\.lwjgl\.sdl\.SDLMouse\.SDL_WarpMouseInWindow\(([^,]+), \(float\) \(([^,]+)\), \(float\) \(([^;]+)\)\);""", "org.lwjgl.glfw.GLFW.glfwSetCursorPos($1, $2, $3);"),
    listOf("""\brp\.bindTexture\(""", "rp.setUniform(", """\brp\.setUniform\((?="\w+Sampler)""", "rp.bindTexture("),
)

stonecutter parameters {
    replacements {
        // 1.21.11 renamed ResourceLocation to Identifier
        string(current.parsed >= "1.21.11") {
            replace("ResourceLocation", "Identifier")
        }
        // Stonecutter applies a rule backwards on versions where its condition is false. src/ is always
        // written for 1.21.11, so the backward direction must never fire: it gets a pattern that matches nothing.
        // (The reverse fields kept in the lists below are documentation only.)
        val never = "(?!)"
        fun forward(on: Boolean, from: String, to: String) =
            regex(on) { replace(Regex.escape(from), java.util.regex.Matcher.quoteReplacement(to), never, "") }
        val v262 = current.parsed >= "26.2"
        val n = Names(current.parsed >= "26.3")
        for ((from, to) in renames262(n)) forward(v262, from, to)
        for ((p, r) in regex262(n)) regex(v262) { replace(p, r, never, "") }
        val v263 = current.parsed >= "26.3"
        for ((from, to) in renames263) forward(v263, from, to)
        for ((p, r) in regex263) regex(v263) { replace(p, r, never, "") }
    }
}

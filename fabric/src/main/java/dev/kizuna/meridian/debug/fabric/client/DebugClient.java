package dev.kizuna.meridian.debug.fabric.client;

import dev.kizuna.meridian.debug.AddonProgressDisplay;
import dev.kizuna.meridian.debug.fabric.LensStatePayload;
import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.protocol.pb.BodyMessages.MeridianCondition;
import dev.kizuna.meridian.protocol.pb.BodyMessages.PartDefinition;
import dev.kizuna.meridian.protocol.pb.BodyMessages.PartState;
import dev.kizuna.meridian.protocol.pb.BodyMessages.TissueDefinition;
import dev.kizuna.meridian.protocol.pb.BodyMessages.TissueState;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 肢体透视镜 HUD；所有数值来自服务端快照包。 */
public final class DebugClient implements ClientModInitializer {
    private static final int PANEL_WIDTH = 190;
    private static final int PANEL_X_MARGIN = 8;
    private static final int PANEL_Y = 20;
    private static final int BAR_WIDTH = 82;
    private static final int BAR_HEIGHT = 4;
    private static final int LINE_HEIGHT = 10;
    private static final Identifier LENS_ID = Identifier.fromNamespaceAndPath("meridian_debug", "limb_lens");
    private static final int PANEL_TEXT_X_OFFSET = 5;
    private static final int HEADER_TEXT_Y_OFFSET = 4;
    private static final int NO_BODY_TEXT_Y_OFFSET = 16;
    private static final int NO_BODY_PANEL_HEIGHT = 34;
    private static final int BASE_PANEL_HEIGHT = 58;
    private static final int ADDON_LINE_HEIGHT = 12;
    private static final int ADDON_ICON_SIZE = 8;
    private static final int ADDON_TEXT_GAP = 3;
    private static final int PART_LINES_PER_PART = 2;
    private static final int PANEL_BACKGROUND = 0x99000000;
    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int WARNING_TEXT_COLOR = 0xFFFF8080;
    private static final int STATUS_TEXT_COLOR = 0xFFFFD080;
    private static final int BAR_BACKGROUND = 0xFF4A4A4A;
    private static final int BAR_FOREGROUND = 0xFF55CC55;
    private static volatile LensState state = LensState.NONE;

    @Override
    public void onInitializeClient() {
        // 收包回调已在客户端主线程上，直接切换 HUD 读取的状态。
        // 原 HUD 回调在原版界面之后绘制，26.2 改为登记到 HUD 层末尾。
        ClientPlayNetworking.registerGlobalReceiver(LensStatePayload.TYPE, (payload, context) -> {
            if (!payload.hasTarget()) {
                state = LensState.NONE;
                return;
            }
            state = decode(payload.targetName(), payload.body());
        });
        HudElementRegistry.addLast(LENS_ID, (graphics, deltaTracker) -> render(graphics));
    }

    private static LensState decode(String targetName, byte[] bodyBytes) {
        // 服务端已限制目标和包大小；解析失败时清空面板而不是显示旧快照。
        if (bodyBytes.length == 0) {
            return new LensState(targetName, null);
        }
        try {
            return new LensState(targetName, BodySnapshot.parseFrom(bodyBytes));
        } catch (com.google.protobuf.InvalidProtocolBufferException failure) {
            return LensState.NONE;
        }
    }

    private void render(GuiGraphicsExtractor context) {
        // 不手持透视镜时不渲染旧状态；服务端也不会继续发送新包。
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !isHoldingLens(client)) {
            return;
        }
        LensState current = state;
        if (current == LensState.NONE) {
            return;
        }
        int x = client.getWindow().getGuiScaledWidth() - PANEL_WIDTH - PANEL_X_MARGIN;
        int y = PANEL_Y;
        BodySnapshot body = current.body();
        List<AddonProgressDisplay> addons = visibleAddonProgress(body);
        int height = panelHeight(body, addons);
        context.fill(x, y, x + PANEL_WIDTH, y + height, PANEL_BACKGROUND);
        context.text(client.font, Component.literal("透视：" + current.targetName()),
                x + PANEL_TEXT_X_OFFSET, y + HEADER_TEXT_Y_OFFSET, TEXT_COLOR);
        if (body == null) {
            context.text(client.font, Component.literal("无身体"),
                    x + PANEL_TEXT_X_OFFSET, y + NO_BODY_TEXT_Y_OFFSET, WARNING_TEXT_COLOR);
            return;
        }
        renderBody(context, client, body, addons, x + PANEL_TEXT_X_OFFSET, y + NO_BODY_TEXT_Y_OFFSET);
    }

    private static int panelHeight(BodySnapshot body, List<AddonProgressDisplay> addons) {
        // 高度按实际部位数量增长，保证每个部位都有自己的条目。
        if (body == null) {
            return NO_BODY_PANEL_HEIGHT;
        }
        int partLines = body.getStructure().getPartsCount() * PART_LINES_PER_PART;
        return BASE_PANEL_HEIGHT + partLines * LINE_HEIGHT + addons.size() * ADDON_LINE_HEIGHT;
    }

    private static void renderBody(GuiGraphicsExtractor context, Minecraft client, BodySnapshot body,
                                   List<AddonProgressDisplay> addons, int x, int y) {
        // 部位、总量、体力和真元均从同一份服务端快照计算。
        var structure = body.getStructure();
        var partStates = body.getPartStatesList();
        Map<String, PartState> states = new HashMap<>();
        partStates.forEach(part -> states.put(part.getId(), part));
        int line = y;
        for (PartDefinition definition : structure.getPartsList()) {
            PartState part = states.get(definition.getId());
            double current;
            if (part == null) {
                current = 0;
            } else {
                current = part.getHp();
            }
            line = drawBar(context, client, definition.getDisplayName(), current, definition.getMaxHp(), x, line);
        }
        double currentHp = partStates.stream().mapToDouble(PartState::getHp).sum();
        double maximumHp = structure.getPartsList().stream().mapToDouble(PartDefinition::getMaxHp).sum();
        int totalLine = drawValue(context, client, "总血量", currentHp, maximumHp, x, line);
        double[] stamina = stamina(body);
        int staminaLine = drawValue(context, client, "体力", stamina[0], stamina[1], x, totalLine);
        double qi = qi(body);
        int qiLine = drawValue(context, client, "真元", qi, qi, x, staminaLine);
        String status = status(body);
        context.text(client.font, Component.literal("状态：" + status), x, qiLine,
                STATUS_TEXT_COLOR);
        int addonLine = qiLine + LINE_HEIGHT;
        for (AddonProgressDisplay addon : addons) {
            addonLine = drawAddon(context, client, addon, x, addonLine);
        }
    }

    private static List<AddonProgressDisplay> visibleAddonProgress(BodySnapshot body) {
        if (body == null) {
            return List.of();
        }
        return AddonProgressDisplay.from(body.getAddonProgressMap()).stream()
                .filter(entry -> Language.getInstance().has(entry.translationKey()))
                .toList();
    }

    private static int drawAddon(GuiGraphicsExtractor context, Minecraft client,
                                 AddonProgressDisplay addon, int x, int y) {
        Identifier icon = Identifier.fromNamespaceAndPath(addon.namespace(),
                "textures/gui/lens/" + addon.path() + ".png");
        int textX = x;
        if (client.getResourceManager().getResource(icon).isPresent()) {
            context.blit(RenderPipelines.GUI_TEXTURED, icon, x, y, 0, 0,
                    ADDON_ICON_SIZE, ADDON_ICON_SIZE, ADDON_ICON_SIZE, ADDON_ICON_SIZE);
            textX += ADDON_ICON_SIZE + ADDON_TEXT_GAP;
        }
        Component text = Component.translatable(addon.translationKey(), addon.value());
        context.text(client.font, text, textX, y, TEXT_COLOR);
        return y + ADDON_LINE_HEIGHT;
    }

    private static int drawBar(GuiGraphicsExtractor context, Minecraft client, String label,
                               double current, double maximum, int x, int y) {
        // 先画标签和数字，再按比例填充条形图，负值和超上限由 clamp 处理。
        String text = String.format(java.util.Locale.ROOT, "%s %.1f/%.1f", label, current, maximum);
        context.text(client.font, Component.literal(text), x, y, TEXT_COLOR);
        int barY = y + LINE_HEIGHT;
        context.fill(x, barY, x + BAR_WIDTH, barY + BAR_HEIGHT, BAR_BACKGROUND);
        double ratio;
        if (maximum > 0) {
            ratio = current / maximum;
        } else {
            ratio = 0;
        }
        int filled = Mth.clamp((int) Math.round(ratio * BAR_WIDTH), 0, BAR_WIDTH);
        context.fill(x, barY, x + filled, barY + BAR_HEIGHT, BAR_FOREGROUND);
        return barY + BAR_HEIGHT + LINE_HEIGHT;
    }

    private static int drawValue(GuiGraphicsExtractor context, Minecraft client, String label,
                                 double current, double maximum, int x, int y) {
        // 汇总值使用和部位相同的数字精度，方便与聊天快照对照。
        String text = String.format(java.util.Locale.ROOT, "%s %.1f/%.1f", label, current, maximum);
        context.text(client.font, Component.literal(text), x, y, TEXT_COLOR);
        return y + LINE_HEIGHT;
    }

    private static double[] stamina(BodySnapshot body) {
        // 体力由有耐力上限的组织容量减去当前疲劳得到，不伪造额外身体字段。
        Map<String, TissueState> states = new HashMap<>();
        body.getTissueStatesList().forEach(tissue -> states.put(tissue.getId(), tissue));
        double maximum = 0;
        double current = 0;
        for (TissueDefinition definition : body.getStructure().getTissuesList()) {
            if (!definition.getCapacity().hasEnduranceJoules()) {
                continue;
            }
            double capacity = definition.getCapacity().getEnduranceJoules();
            TissueState state = states.get(definition.getId());
            double fatigue;
            if (state == null) {
                fatigue = 0;
            } else {
                fatigue = state.getFatigue();
            }
            maximum += capacity;
            current += Math.max(0, capacity - fatigue);
        }
        return new double[]{current, maximum};
    }

    private static double qi(BodySnapshot body) {
        // 真元总量汇总内腔、外壁、器官缓存和在途明细。
        double total = 0;
        for (var state : body.getMeridianStatesList()) {
            total += state.getLumenQi().getEntriesList().stream()
                    .mapToDouble(entry -> entry.getAmount()).sum();
            total += state.getWallQi().getEntriesList().stream()
                    .mapToDouble(entry -> entry.getAmount()).sum();
        }
        for (var state : body.getOrganStatesList()) {
            total += state.getBuffer().getEntriesList().stream()
                    .mapToDouble(entry -> entry.getAmount()).sum();
        }
        for (var transit : body.getTransitsList()) {
            total += transit.getCargo().getEntriesList().stream()
                    .mapToDouble(entry -> entry.getAmount()).sum();
        }
        return total;
    }

    private static String status(BodySnapshot body) {
        // 当前协议没有独立部位伤病枚举，展示已有经脉条件；全部完整时显示完好。
        for (var state : body.getMeridianStatesList()) {
            if (state.getCondition() != MeridianCondition.INTACT) {
                return switch (state.getCondition()) {
                    case LEAKING -> "破漏";
                    case SEVERED -> "断裂";
                    default -> "完好";
                };
            }
        }
        return "完好";
    }

    private static boolean isHoldingLens(Minecraft client) {
        // 客户端只决定是否显示，目标和数据仍由服务端包提供。
        var lens = BuiltInRegistries.ITEM.getValue(LENS_ID);
        return client.player.getMainHandItem().is(lens) || client.player.getOffhandItem().is(lens);
    }

    private record LensState(String targetName, BodySnapshot body) {
        private static final LensState NONE = new LensState("", null);
    }
}

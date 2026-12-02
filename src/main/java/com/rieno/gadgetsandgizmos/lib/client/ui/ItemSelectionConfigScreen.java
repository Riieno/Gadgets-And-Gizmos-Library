package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.client.render.GuiTextureRegion;
import com.rieno.gadgetsandgizmos.lib.item.ItemSelectionConfig;
import com.rieno.gadgetsandgizmos.lib.network.ItemSelectionPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Edit registered held or worn item choices through the caller's painted modal artwork
public final class ItemSelectionConfigScreen extends Screen{
    private static final Map<ResourceLocation, Appearance> APPEARANCES = new ConcurrentHashMap<>();
    private static UUID pending;
    private static ResourceLocation pendingId;
    private static int requestedAt;
    private final UUID token;
    private final Appearance appearance;
    private final ItemSelectionConfig.Definition definition;
    private final LinkedHashSet<ResourceLocation> selected;
    private PaintedListModal<ItemSelectionConfig.Option> list;
    private boolean saved;

    public static void register(ResourceLocation id, Appearance appearance){
        if(APPEARANCES.putIfAbsent(id, appearance) != null) throw new IllegalStateException("Item selection artwork already registered: " + id);
        ItemSelectionPackets.clientHandler(ItemSelectionConfigScreen::receive);
    }

    public static void open(ResourceLocation id){
        Minecraft mc = Minecraft.getInstance();
        if(mc.player == null || mc.level == null || mc.screen != null || !APPEARANCES.containsKey(id)) return;
        if(pending != null && mc.player.tickCount - requestedAt >= 0 && mc.player.tickCount - requestedAt < 100) return;
        int slot = ItemSelectionConfig.findSlot(mc.player, id);
        if(slot < 0) return;
        pending = UUID.randomUUID(); pendingId = id; requestedAt = mc.player.tickCount;
        PacketDistributor.sendToServer(new ItemSelectionPackets.Begin(id, slot, pending));
    }

    private static void receive(ItemSelectionPackets.Opened opened){
        Minecraft mc = Minecraft.getInstance();
        if(!opened.token().equals(pending) || !opened.id().equals(pendingId)) return;
        pending = null; pendingId = null;
        var appearance = APPEARANCES.get(opened.id());
        var definition = ItemSelectionConfig.definition(opened.id());
        if(mc.player != null && mc.level != null && mc.screen == null && appearance != null && definition != null)
            mc.setScreen(new ItemSelectionConfigScreen(opened, definition, appearance));
    }

    private ItemSelectionConfigScreen(ItemSelectionPackets.Opened opened, ItemSelectionConfig.Definition definition, Appearance appearance){
        super(appearance.title());
        token = opened.token(); this.definition = definition; this.appearance = appearance;
        selected = new LinkedHashSet<>(opened.selected());
    }

    @Override protected void init(){
        if(list != null) return;
        list = new PaintedListModal<ItemSelectionConfig.Option>(appearance.list(), ItemSelectionConfig.Option::label, option -> List.of())
                .withSelection(option -> selected.contains(option.id()), appearance.checked(), appearance.unchecked(), appearance.labelInset());
        list.setEntries(definition.options());
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick){}
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick){
        list.render(graphics, font, width, height, mouseX, mouseY, title, Component.empty(), appearance.footer(),
                net.minecraft.network.chat.CommonComponents.GUI_DONE);
    }
    @Override public boolean mouseClicked(double x, double y, int button){
        return list.mouseClicked(width, height, x, y, button, option -> {
            if(!selected.remove(option.id())) selected.add(option.id());
        }, this::onClose);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy){ return list.mouseDragged(width, height, y, button); }
    @Override public boolean mouseReleased(double x, double y, int button){ return list.mouseReleased(); }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy){ return list.mouseScrolled(width, height, x, y, sy); }
    @Override public boolean keyPressed(int key, int scan, int modifiers){ return list.keyPressed(key, this::onClose); }
    @Override public boolean isPauseScreen(){ return false; }
    @Override public void onClose(){
        if(!saved && minecraft.player != null && minecraft.getConnection() != null){
            saved = true;
            PacketDistributor.sendToServer(new ItemSelectionPackets.Save(token, List.copyOf(selected)));
        }
        minecraft.setScreen(null);
    }

    public record Appearance(Component title, Component footer, PaintedListModal.Appearance list,
                             GuiTextureRegion checked, GuiTextureRegion unchecked, int labelInset){
        public Appearance(Component title, Component footer, PaintedListModal.Appearance list, GuiTextureRegion checked, GuiTextureRegion unchecked){
            this(title, footer, list, checked, unchecked, 24);
        }
    }
}

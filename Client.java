package com.chaosweaver;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class Client {
    static int selected = 0;

    static final KeyMapping CAST = key("cast", InputConstants.KEY_R);
    static final KeyMapping PREV = key("prev", InputConstants.KEY_Z);
    static final KeyMapping NEXT = key("next", InputConstants.KEY_X);
    static final KeyMapping WHEEL = key("wheel", InputConstants.KEY_V);
    static final KeyMapping COLORS = key("colors", InputConstants.KEY_G);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.chaosweaver." + name, code, "key.categories.chaosweaver");
    }

    private static boolean crowned() {
        var p = Minecraft.getInstance().player;
        return p != null && p.getItemBySlot(EquipmentSlot.HEAD).is(ChaosWeaver.DIADEM.get());
    }

    static void icon(GuiGraphics g, Spell s, int x, int y) {
        var texture = ChaosWeaver.rl("textures/spell/" + s.name().toLowerCase(java.util.Locale.ROOT) + ".png");
        g.blit(texture, x, y, 0, 0, 16, 16, 16, 16);
    }

    @EventBusSubscriber(modid = ChaosWeaver.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            e.register(CAST);
            e.register(PREV);
            e.register(NEXT);
            e.register(WHEEL);
            e.register(COLORS);
        }

        @SubscribeEvent
        public static void hud(RegisterGuiLayersEvent e) {
            e.registerAboveAll(ChaosWeaver.rl("hud"), (g, delta) -> {
                Minecraft mc = Minecraft.getInstance();
                if (!crowned() || mc.options.hideGui) return;
                Net.State state = Net.last;
                int color = 0xFF000000 | state.color();
                int x = 8, y = g.guiHeight() - 52;
                Spell[] all = Spell.values();
                Spell current = all[selected];
                // предыдущее, текущее и следующее заклинание
                for (int i = -1; i <= 1; i++) {
                    Spell s = all[Math.floorMod(selected + i, all.length)];
                    int sx = x + (i + 1) * 24;
                    g.fill(sx, y, sx + 20, y + 20, i == 0 ? color : 0x80000000);
                    g.fill(sx + 1, y + 1, sx + 19, y + 19, 0xD0100808);
                    icon(g, s, sx + 2, y + 2);
                    if ((state.readyMask() & (1 << s.ordinal())) == 0) g.fill(sx + 1, y + 1, sx + 19, y + 19, 0xB0000000);
                }
                g.drawString(mc.font, Component.translatable(current.key()), x, y - 11, color);
                g.fill(x, y + 24, x + 102, y + 31, 0xC0000000);
                g.fill(x + 1, y + 25, x + 1 + state.mana(), y + 30, color);
            });
        }
    }

    @EventBusSubscriber(modid = ChaosWeaver.ID, value = Dist.CLIENT)
    public static final class Ticks {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null || !crowned()) return;
            int n = Spell.values().length;
            while (PREV.consumeClick()) selected = Math.floorMod(selected - 1, n);
            while (NEXT.consumeClick()) selected = Math.floorMod(selected + 1, n);
            while (CAST.consumeClick()) PacketDistributor.sendToServer(new Net.Cast(selected));
            while (WHEEL.consumeClick()) mc.setScreen(new Wheel());
            while (COLORS.consumeClick()) mc.setScreen(new ColorMenu());
        }
    }

    /** Колесо выбора заклинания. */
    static final class Wheel extends Screen {
        Wheel() { super(Component.translatable("screen.chaosweaver.wheel")); }

        private int[] slot(int i) {
            double a = Math.PI * 2 * i / Spell.values().length - Math.PI / 2;
            int r = Math.min(width, height) / 2 - 30;
            return new int[] { width / 2 + (int) (Math.cos(a) * r) - 12, height / 2 + (int) (Math.sin(a) * r) - 12 };
        }

        private int hovered(double mx, double my) {
            for (int i = 0; i < Spell.values().length; i++) {
                int[] s = slot(i);
                if (mx >= s[0] && mx < s[0] + 24 && my >= s[1] && my < s[1] + 24) return i;
            }
            return -1;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my, float partial) {
            super.render(g, mx, my, partial);
            int color = 0xFF000000 | Net.last.color();
            int over = hovered(mx, my);
            for (int i = 0; i < Spell.values().length; i++) {
                int[] s = slot(i);
                g.fill(s[0], s[1], s[0] + 24, s[1] + 24, i == over || i == selected ? color : 0x90000000);
                g.fill(s[0] + 2, s[1] + 2, s[0] + 22, s[1] + 22, 0xF0140A0A);
                icon(g, Spell.values()[i], s[0] + 4, s[1] + 4);
            }
            Spell shown = Spell.values()[over >= 0 ? over : selected];
            g.drawCenteredString(font, Component.translatable(shown.key()), width / 2, height / 2 - 4, color);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            int i = hovered(mx, my);
            if (i >= 0) {
                selected = i;
                onClose();
                return true;
            }
            return super.mouseClicked(mx, my, button);
        }

        @Override public boolean isPauseScreen() { return false; }
    }

    /** Меню цвета магии. */
    static final class ColorMenu extends Screen {
        private static final int[] PRESETS = { 0xE0102A, 0x9B30FF, 0x1E90FF, 0x20D060, 0xFFB000, 0xF0F0F0 };
        private int rgb = Net.last.color();

        ColorMenu() { super(Component.translatable("screen.chaosweaver.colors")); }

        @Override
        protected void init() {
            int left = width / 2 - 100;
            String[] names = { "R", "G", "B" };
            for (int c = 0; c < 3; c++) {
                int shift = 16 - c * 8;
                String name = names[c];
                addRenderableWidget(new AbstractSliderButton(left, 70 + c * 24, 200, 20, Component.empty(), ((rgb >> shift) & 255) / 255.0) {
                    { updateMessage(); }
                    @Override protected void updateMessage() {
                        setMessage(Component.literal(name + ": " + (int) Math.round(value * 255)));
                    }
                    @Override protected void applyValue() {
                        rgb = (rgb & ~(255 << shift)) | ((int) Math.round(value * 255) << shift);
                    }
                });
            }
            for (int i = 0; i < PRESETS.length; i++) {
                int preset = PRESETS[i];
                addRenderableWidget(Button.builder(Component.literal("■").withColor(preset), b -> {
                    rgb = preset;
                    rebuildWidgets();
                }).bounds(left + i * 34, 146, 30, 20).build());
            }
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                    .bounds(left, 176, 200, 20).build());
        }

        @Override
        public void render(GuiGraphics g, int mx, int my, float partial) {
            super.render(g, mx, my, partial);
            g.drawCenteredString(font, title, width / 2, 24, 0xFFFFFF);
            g.fill(width / 2 - 100, 40, width / 2 + 100, 60, 0xFF000000 | rgb);
        }

        @Override
        public void onClose() {
            PacketDistributor.sendToServer(new Net.Color(rgb));
            super.onClose();
        }
    }
}

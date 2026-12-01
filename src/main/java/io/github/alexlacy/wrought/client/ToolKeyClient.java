package io.github.alexlacy.wrought.client;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.forge.ToolKey;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** The tool ability key (default R, rebindable): tells the server when it goes down and when it comes up. */
@EventBusSubscriber(modid = Wrought.MODID, value = Dist.CLIENT)
public final class ToolKeyClient {
    private ToolKeyClient() {}

    public static final KeyMapping.Category CATEGORY = new KeyMapping.Category(Wrought.id("wrought"));
    public static final KeyMapping KEY = new KeyMapping("key.wrought.tool_ability", com.mojang.blaze3d.platform.InputConstants.KEY_R, CATEGORY);
    private static boolean down;

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(KEY);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean now = mc.player != null && KEY.isDown();
        if (now == down) return;
        down = now;
        if (mc.player != null && mc.getConnection() != null) ClientPacketDistributor.sendToServer(new ToolKey.Press(now));
    }
}

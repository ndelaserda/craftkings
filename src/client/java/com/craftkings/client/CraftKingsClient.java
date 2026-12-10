package com.craftkings.client;

import com.craftkings.client.gui.SportsbookScreen;
import com.craftkings.network.CraftKingsNetworking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

public class CraftKingsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(CraftKingsNetworking.SportsbookSyncPayload.TYPE, (payload, context) -> {
			Minecraft client = context.client();
			client.execute(() -> {
				if (client.gui.screen() instanceof SportsbookScreen currentScreen) {
					currentScreen.applySync(payload);
				} else if (payload.openScreen()) {
					client.gui.setScreen(new SportsbookScreen(payload));
				}
			});
		});
	}
}

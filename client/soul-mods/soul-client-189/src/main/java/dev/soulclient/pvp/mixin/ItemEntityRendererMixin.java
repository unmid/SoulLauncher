package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.model.block.BakedModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Item physics: dropped things tumble while they fall and then lie on the ground. */
@Mixin(ItemEntityRenderer.class)
abstract class ItemEntityRendererMixin {
	@Shadow
	private int scaledStackSize(ItemStack s) {
		throw new AssertionError();
	}

	@Inject(method = "applyItemBobbing", at = @At("HEAD"), cancellable = true)
	private void soul$lie(ItemEntity e, double x, double y, double z, float tickDelta, BakedModel model, CallbackInfoReturnable<Integer> cir) {
		if (!Cfg.ITEM_PHYSICS.on() || e.getItem().getItem() == null) {
			return;
		}
		boolean block = model.isGui3d();
		GlStateManager.translatef((float) x, (float) y + (block ? 0.125F : 0.03F), (float) z);
		GlStateManager.rotatef((e.getNetworkId() * 67) % 360, 0, 1, 0);
		if (!e.onGround) {
			GlStateManager.rotatef((e.getAge() + tickDelta) * 14, 1, 0, 0);
		} else if (!block) {
			GlStateManager.rotatef(90, 1, 0, 0);
		}
		GlStateManager.color4f(1, 1, 1, 1);
		cir.setReturnValue(scaledStackSize(e.getItem()));
	}
}

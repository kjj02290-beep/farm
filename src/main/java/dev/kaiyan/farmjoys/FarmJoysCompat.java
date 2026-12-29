package dev.kaiyan.farmjoys;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

@Mod(FarmJoysCompat.MOD_ID)
@Mod.EventBusSubscriber(modid = FarmJoysCompat.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FarmJoysCompat {
    public static final String MOD_ID = "farmjoys";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LITTLE_JOYS_HANDLER =
            "net.blay09.mods.littlejoys.handler.DropRushHandler";

    private static volatile Method rollForDropRushMethod;
    private static volatile boolean methodLookupAttempted;

    public FarmJoysCompat() {
        LOGGER.info("[FarmJoys] Farm & Charm x Little Joys compatibility loaded. "
                + "Supported right-click crops: strawberry and tomato.");
    }

    /**
     * Farm & Charm strawberries and tomatoes use Block#use for normal harvest.
     * This event occurs before Block#use changes the crop age, so pass the
     * mature BlockState to Little Joys while it is still available.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickCrop(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled()
                || event.getUseBlock() == Event.Result.DENY
                || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }

        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        if (player instanceof FakePlayer
                || player.getAbilities().instabuild
                || EnchantmentHelper.hasSilkTouch(player.getMainHandItem())) {
            return;
        }

        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        String blockId = blockId(state);

        if (!isFarmAndCharmRightClickHarvest(state)) {
            return;
        }

        // TomatoCropBlock explicitly declines its normal harvest interaction
        // while bone meal is held.
        if (blockId.startsWith("farm_and_charm:tomato_crop")
                && player.getItemInHand(event.getHand()).is(Items.BONE_MEAL)) {
            return;
        }

        boolean triggered = rollLittleJoysDropRush(level, pos, state, player);
        LOGGER.info("[FarmJoys] Right-click harvest detected: {} at {}. "
                        + "Little Joys Drop Rush roll triggered={}",
                blockId, pos, triggered);
    }

    /**
     * Observational hook only. Little Joys already handles ordinary crop
     * breaking through Balm's BreakBlockEvent; this listener must not perform
     * a second roll, otherwise one harvest could roll twice.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCropBlockBroken(BlockEvent.BreakEvent event) {
        if (event.isCanceled()
                || !(event.getLevel() instanceof ServerLevel)
                || !(event.getPlayer() instanceof ServerPlayer player)
                || player instanceof FakePlayer
                || player.getAbilities().instabuild
                || EnchantmentHelper.hasSilkTouch(player.getMainHandItem())) {
            return;
        }

        BlockState state = event.getState();
        String blockId = blockId(state);
        int matureAge = matureAgeForBreakCrop(blockId);
        if (matureAge < 0 || !hasAge(state, matureAge)) {
            return;
        }

        LOGGER.info("[FarmJoys] Mature Farm & Charm break detected: {} at {}. "
                        + "Little Joys handles the Drop Rush roll for this block break.",
                blockId, event.getPos());
    }

    private static int matureAgeForBreakCrop(String blockId) {
        return switch (blockId) {
            case "farm_and_charm:barley_crop",
                 "farm_and_charm:corn_crop",
                 "farm_and_charm:onion_crop" -> 4;
            case "farm_and_charm:lettuce_crop" -> 3;
            case "farm_and_charm:oat_crop" -> 5;
            case "farm_and_charm:strawberry_crop" -> 5;
            case "farm_and_charm:tomato_crop",
                 "farm_and_charm:tomato_crop_body" -> 4;
            default -> -1;
        };
    }

    private static boolean isFarmAndCharmRightClickHarvest(BlockState state) {
        String blockId = blockId(state);
        int requiredAge = switch (blockId) {
            case "farm_and_charm:strawberry_crop" -> 5;
            case "farm_and_charm:tomato_crop",
                 "farm_and_charm:tomato_crop_body" -> 4;
            default -> -1;
        };
        return requiredAge >= 0 && hasAge(state, requiredAge);
    }

    private static boolean hasAge(BlockState state, int expectedAge) {
        Property<?> ageProperty = state.getBlock().getStateDefinition().getProperty("age");
        if (ageProperty == null) {
            return false;
        }

        Comparable<?> ageValue = state.getValues().get(ageProperty);
        return ageValue != null && Integer.toString(expectedAge).equals(ageValue.toString());
    }

    private static String blockId(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private static boolean rollLittleJoysDropRush(ServerLevel level, BlockPos pos,
                                                  BlockState state, ServerPlayer player) {
        try {
            Method method = getRollForDropRushMethod();
            if (method == null) {
                LOGGER.error("[FarmJoys] Little Joys DropRushHandler.rollForDropRush "
                        + "was not found. Verify that Little Joys 20.1.20 or newer is loaded.");
                return false;
            }

            Object result = method.invoke(null, level, pos, state, player);
            return result instanceof Boolean triggered && triggered;
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause() != null ? exception.getCause() : exception;
            LOGGER.error("[FarmJoys] Little Joys failed while rolling a Drop Rush.", cause);
        } catch (ReflectiveOperationException | LinkageError exception) {
            LOGGER.error("[FarmJoys] Unable to call Little Joys' Drop Rush handler.", exception);
        }
        return false;
    }

    private static Method getRollForDropRushMethod() {
        Method method = rollForDropRushMethod;
        if (method != null || methodLookupAttempted) {
            return method;
        }

        synchronized (FarmJoysCompat.class) {
            if (rollForDropRushMethod != null || methodLookupAttempted) {
                return rollForDropRushMethod;
            }

            methodLookupAttempted = true;
            try {
                Class<?> handler = Class.forName(LITTLE_JOYS_HANDLER);
                rollForDropRushMethod = handler.getMethod(
                        "rollForDropRush",
                        ServerLevel.class,
                        BlockPos.class,
                        BlockState.class,
                        ServerPlayer.class
                );
                LOGGER.info("[FarmJoys] Connected to Little Joys Drop Rush API.");
            } catch (ReflectiveOperationException | LinkageError exception) {
                LOGGER.error("[FarmJoys] Little Joys Drop Rush API could not be found.", exception);
            }
            return rollForDropRushMethod;
        }
    }
}

package dev.kaiyan.farmjoys;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

@Mod(FarmJoysCompat.MOD_ID)
public final class FarmJoysCompat {
    public static final String MOD_ID = "farmjoys";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LITTLE_JOYS_HANDLER =
            "net.blay09.mods.littlejoys.handler.DropRushHandler";

    private static volatile Method rollForDropRushMethod;
    private static volatile boolean methodLookupAttempted;
    private static volatile boolean methodLookupFailedLogged;

    public FarmJoysCompat() {
        LOGGER.info("Farm & Charm x Little Joys compatibility loaded.");
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class ForgeEvents {
        private ForgeEvents() {
        }

        /**
         * Strawberry and tomato are harvested through Block#use rather than
         * a block-break event in Farm & Charm. Little Joys normally listens to
         * block breaking, so call its public roll method before Farm & Charm
         * changes the crop state.
         */
        @SubscribeEvent(priority = EventPriority.HIGH)
        public static void onRightClickCrop(PlayerInteractEvent.RightClickBlock event) {
            if (event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND) {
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

            if (!isFarmAndCharmRightClickHarvest(state)) {
                return;
            }

            // TomatoCropBlock deliberately returns PASS while bone meal is held.
            // Do not create a Drop Rush for an interaction that is not a harvest.
            String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            if (blockId.startsWith("farm_and_charm:tomato_crop")
                    && player.getItemInHand(event.getHand()).is(Items.BONE_MEAL)) {
                return;
            }

            rollLittleJoysDropRush(level, pos, state, player);
        }
    }

    private static boolean isFarmAndCharmRightClickHarvest(BlockState state) {
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();

        final int requiredAge = switch (blockId) {
            case "farm_and_charm:strawberry_crop" -> 5;
            case "farm_and_charm:tomato_crop",
                 "farm_and_charm:tomato_crop_body" -> 4;
            default -> -1;
        };

        if (requiredAge < 0) {
            return false;
        }

        Property<?> ageProperty = state.getBlock().getStateDefinition().getProperty("age");
        if (ageProperty == null) {
            return false;
        }

        Comparable<?> ageValue = state.getValues().get(ageProperty);
        return ageValue != null && Integer.toString(requiredAge).equals(ageValue.toString());
    }

    private static void rollLittleJoysDropRush(ServerLevel level, BlockPos pos,
                                               BlockState state, ServerPlayer player) {
        try {
            Method method = getRollForDropRushMethod();
            if (method == null) {
                return;
            }

            method.invoke(null, level, pos, state, player);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause() != null ? exception.getCause() : exception;
            LOGGER.error("Little Joys could not roll a Drop Rush for a Farm & Charm harvest.", cause);
        } catch (ReflectiveOperationException | LinkageError exception) {
            LOGGER.error("Unable to call Little Joys' Drop Rush handler.", exception);
        }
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
            } catch (ReflectiveOperationException | LinkageError exception) {
                if (!methodLookupFailedLogged) {
                    methodLookupFailedLogged = true;
                    LOGGER.error("Little Joys Drop Rush API could not be found. Check the installed Little Joys version.", exception);
                }
            }
            return rollForDropRushMethod;
        }
    }
}

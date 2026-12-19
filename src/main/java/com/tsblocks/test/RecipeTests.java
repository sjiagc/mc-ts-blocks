package com.tsblocks.test;

import java.util.List;
import java.util.function.Consumer;

import com.tsblocks.TsBlocks;
import com.tsblocks.TsContent;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** In-game tests that the crafting recipes load and produce the right items. */
public final class RecipeTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, TsBlocks.MODID);
    private static final Identifier STRUCTURE = Identifier.fromNamespaceAndPath(TsBlocks.MODID, "empty_8x4x8");

    private static final List<DeferredHolder<Consumer<GameTestHelper>, Consumer<GameTestHelper>>> TESTS = List.of(
            FUNCTIONS.register("recipe_wire", () -> RecipeTests::wire),
            FUNCTIONS.register("recipe_switch_block", () -> RecipeTests::switchBlock));

    private RecipeTests() {
    }

    public static void register(IEventBus modEventBus) {
        if (!GameTestHooks.isGametestEnabled()) {
            return;
        }
        FUNCTIONS.register(modEventBus);
        modEventBus.addListener(RecipeTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(
                Identifier.fromNamespaceAndPath(TsBlocks.MODID, "recipes"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (var fn : TESTS) {
            event.registerTest(fn.getId(), new FunctionGameTestInstance(fn.getKey(), new TestData<>(env, STRUCTURE, 20, 0, true)));
        }
    }

    /** Crafts the grid (row by row, null for empty) and asserts the result. */
    private static void assertCrafts(GameTestHelper helper, int width, int height, List<Item> grid, Item expected, int count) {
        List<ItemStack> stacks = grid.stream().map(item -> item == null ? ItemStack.EMPTY : new ItemStack(item)).toList();
        CraftingInput input = CraftingInput.of(width, height, stacks);
        ItemStack result = helper.getLevel().recipeAccess()
                .getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
                .map(holder -> holder.value().assemble(input))
                .orElse(ItemStack.EMPTY);
        if (!result.is(expected) || result.getCount() != count) {
            helper.fail("Expected " + count + " x " + expected + " but crafted " + result);
        }
    }

    /** Redstone dust and a copper ingot, in either order, make four wires. */
    private static void wire(GameTestHelper helper) {
        assertCrafts(helper, 2, 1, java.util.Arrays.asList(Items.REDSTONE, Items.COPPER_INGOT), TsContent.WIRE_ITEM.get(), 4);
        assertCrafts(helper, 1, 2, java.util.Arrays.asList(Items.COPPER_INGOT, Items.REDSTONE), TsContent.WIRE_ITEM.get(), 4);
        helper.succeed();
    }

    /** Copper in the corners, redstone on the edges, gold in the centre: one switch block. */
    private static void switchBlock(GameTestHelper helper) {
        Item c = Items.COPPER_INGOT;
        Item r = Items.REDSTONE;
        Item g = Items.GOLD_INGOT;
        assertCrafts(helper, 3, 3, List.of(c, r, c, r, g, r, c, r, c), TsContent.SWITCH_BLOCK_ITEM.get(), 1);
        helper.succeed();
    }
}

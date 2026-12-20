package com.tsblocks.test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import com.tsblocks.TsBlocks;
import com.tsblocks.TsContent;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import ts.mc.common.recipe.TsRecipes;

/**
 * In-game tests that the crafting recipes load, produce the right items and show in the recipe book's TS tab, and
 * that the advancements unlocking them sit in the TS advancement tab.
 */
public final class RecipeTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, TsBlocks.MODID);
    private static final Identifier STRUCTURE = Identifier.fromNamespaceAndPath(TsBlocks.MODID, "empty_8x4x8");

    private static final List<DeferredHolder<Consumer<GameTestHelper>, Consumer<GameTestHelper>>> TESTS = List.of(
            FUNCTIONS.register("recipe_wire", () -> RecipeTests::wire),
            FUNCTIONS.register("recipe_switch_block", () -> RecipeTests::switchBlock),
            FUNCTIONS.register("advancements_ts_tab", () -> RecipeTests::advancements));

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
            event.registerTest(fn.getId(), new FunctionGameTestInstance(fn.key(), new TestData<>(env, STRUCTURE, 20, 0, true)));
        }
    }

    private static CraftingInput input(int width, int height, List<Item> grid) {
        List<ItemStack> stacks = grid.stream().map(item -> item == null ? ItemStack.EMPTY : new ItemStack(item)).toList();
        return CraftingInput.of(width, height, stacks);
    }

    /**
     * Crafts the grid (row by row, null for empty) and asserts the result, and that the recipe shows in the
     * recipe book's TS tab.
     */
    private static void assertCrafts(GameTestHelper helper, int width, int height, List<Item> grid, Item expected, int count) {
        CraftingInput input = input(width, height, grid);
        RecipeHolder<CraftingRecipe> recipe = helper.getLevel().recipeAccess()
                .getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
                .orElse(null);
        ItemStack result = recipe == null ? ItemStack.EMPTY : recipe.value().assemble(input);
        if (!result.is(expected) || result.getCount() != count) {
            helper.fail("Expected " + count + " x " + expected + " but crafted " + result);
        }
        if (recipe.value().recipeBookCategory() != TsRecipes.TS_CATEGORY.get()) {
            helper.fail("Recipe " + recipe.id() + " is not in the TS recipe book tab");
        }
    }

    /** Asserts that the grid (row by row, null for empty) crafts nothing. */
    private static void assertCraftsNothing(GameTestHelper helper, int width, int height, List<Item> grid) {
        CraftingInput input = input(width, height, grid);
        var recipe = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel());
        if (recipe.isPresent()) {
            helper.fail("Expected no recipe for " + grid + " but found " + recipe.get().id());
        }
    }

    /** Redstone dust directly above a copper ingot, anywhere in the grid, makes four wires. Other layouts make nothing. */
    private static void wire(GameTestHelper helper) {
        Item c = Items.COPPER_INGOT;
        Item r = Items.REDSTONE;
        assertCrafts(helper, 1, 2, List.of(r, c), TsContent.WIRE_ITEM.get(), 4);
        assertCrafts(helper, 3, 3, Arrays.asList(null, null, null, null, null, r, null, null, c), TsContent.WIRE_ITEM.get(), 4);
        assertCraftsNothing(helper, 1, 2, List.of(c, r));
        assertCraftsNothing(helper, 2, 1, List.of(r, c));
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

    /** TS root → Wire (unlocks the wire recipe) → Switch Block (unlocks the switch block recipe), all shown in the tab. */
    private static void advancements(GameTestHelper helper) {
        assertAdvancement(helper, "wire", Identifier.fromNamespaceAndPath(TsContent.NAMESPACE, "root"), "wire");
        assertAdvancement(helper, "switch_block", Identifier.fromNamespaceAndPath(TsContent.NAMESPACE, "wire"), "switch_block");
        helper.succeed();
    }

    private static void assertAdvancement(GameTestHelper helper, String path, Identifier parent, String recipe) {
        Identifier id = Identifier.fromNamespaceAndPath(TsContent.NAMESPACE, path);
        AdvancementHolder holder = helper.getLevel().getServer().getAdvancements().get(id);
        if (holder == null) {
            helper.fail("Advancement " + id + " is missing");
        }
        if (!holder.value().parent().equals(Optional.of(parent))) {
            helper.fail("Advancement " + id + " has parent " + holder.value().parent() + ", expected " + parent);
        }
        if (holder.value().display().isEmpty()) {
            helper.fail("Advancement " + id + " is not shown in a tab");
        }
        var recipeKey = ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath(TsContent.NAMESPACE, recipe));
        if (!holder.value().rewards().recipes().equals(List.of(recipeKey))) {
            helper.fail("Advancement " + id + " unlocks " + holder.value().rewards().recipes() + ", expected " + recipeKey);
        }
    }
}

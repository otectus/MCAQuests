package dev.otectus.mcaquests.quest.guidance;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * "How is this made?", answered from the server's own loaded recipes (1.9.0).
 *
 * <p>Exact, and deliberately modest. A line is written only for a recipe that is actually loaded on
 * this server right now, of a kind the mod understands: a crafting-table recipe, or a furnace-family
 * one. Nothing is inferred for a modded workstation, no plan is built by following ingredients back
 * through other recipes, and at most a few alternatives are shown. A recipe that names a tag or several
 * alternatives for a slot is shown with one of them and marked as having others.
 *
 * <p>Knowing how a thing is made is separate from whether making it that way earns credit: a
 * {@code craft_item} objective counts what comes out of a crafting grid, and its own guide says so.
 *
 * <p>Cached per recipe manager, which the game replaces on every datapack reload, so advice written
 * from an old recipe set is never shown as though the recipe still existed.
 */
public final class RecipeHelp {

    /** How many recipes are looked at for one item before the search gives up. */
    private static final int SCAN_LIMIT = 4096;

    private static final Map<RecipeManager, Map<Object, List<Component>>> CACHE = new WeakHashMap<>();

    private RecipeHelp() {
    }

    /**
     * Up to {@code max} lines describing loaded recipes whose result {@code matches}.
     *
     * @param key identifies what is being asked about, so the answer can be cached; compared by value
     */
    public static List<Component> lines(ServerLevel level, Object key, Predicate<ItemStack> matches, int max) {
        RecipeManager recipes = level.getRecipeManager();
        Map<Object, List<Component>> perManager;
        synchronized (CACHE) {
            perManager = CACHE.computeIfAbsent(recipes, ignored -> new LinkedHashMap<>());
            List<Component> cached = perManager.get(key);
            if (cached != null) {
                return cached.size() > max ? cached.subList(0, max) : cached;
            }
        }
        List<Component> found = new ArrayList<>();
        try {
            // 1.21 hands recipes over in holders; the recipe itself is what is read.
            scan(level, recipes.getAllRecipesFor(RecipeType.CRAFTING).stream().map(RecipeHolder::value).toList(),
                    matches, found,
                    "mcaquests.guide.recipe.crafting");
            scan(level, recipes.getAllRecipesFor(RecipeType.SMELTING).stream().map(RecipeHolder::value).toList(),
                    matches, found,
                    "mcaquests.guide.recipe.smelting");
        } catch (RuntimeException failure) {
            // A modded recipe that cannot describe itself costs its own line and nothing else.
        }
        List<Component> result = List.copyOf(found.size() > 3 ? found.subList(0, 3) : found);
        synchronized (CACHE) {
            if (perManager.size() > 256) {
                perManager.clear();
            }
            perManager.put(key, result);
        }
        return result.size() > max ? result.subList(0, max) : result;
    }

    /** As above, for an {@code ItemTarget}. */
    public static List<Component> lines(ServerLevel level, dev.otectus.mcaquests.quest.target.ItemTarget target,
                                        int max) {
        return lines(level, target, target::matches, max);
    }

    private static <T extends Recipe<?>> void scan(ServerLevel level, List<T> recipes,
                                                   Predicate<ItemStack> matches, List<Component> out, String key) {
        int looked = 0;
        for (T recipe : recipes) {
            if (out.size() >= 3 || ++looked > SCAN_LIMIT) {
                return;
            }
            if (recipe.isSpecial()) {
                continue; // a dynamic recipe has no fixed result or ingredient list to read
            }
            ItemStack result = recipe.getResultItem(level.registryAccess());
            if (result.isEmpty() || !matches.test(result)) {
                continue;
            }
            Component ingredients = ingredients(recipe);
            if (ingredients == null) {
                continue;
            }
            if (recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe) {
                out.add(Component.translatable(key, ingredients, result.getCount(), result.getHoverName()));
            }
        }
    }

    /** "3× Wheat" style list of a recipe's ingredients, or null when it has none to read. */
    private static Component ingredients(Recipe<?> recipe) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, Component> names = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack[] options = ingredient.getItems();
            if (options.length == 0) {
                continue;
            }
            Component name = options[0].getHoverName();
            if (options.length > 1) {
                name = Component.translatable("mcaquests.guide.recipe.or_similar", name);
            }
            String id = name.getString();
            counts.computeIfAbsent(id, ignored -> new int[1])[0]++;
            names.putIfAbsent(id, name);
        }
        if (counts.isEmpty()) {
            return null;
        }
        MutableComponent list = Component.empty();
        boolean first = true;
        for (Map.Entry<String, int[]> entry : counts.entrySet()) {
            if (!first) {
                list.append(Component.literal(", "));
            }
            first = false;
            list.append(Component.translatable("mcaquests.guide.recipe.part", entry.getValue()[0],
                    names.get(entry.getKey())));
        }
        return list;
    }
}

package io.github.genichimaruo.singuloarsenal.compat.jei;

import io.github.genichimaruo.singuloarsenal.ArsenalItems;
import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Keeps the railgun a secret until it is earned. Singulo hides the gunner android and her design memory from JEI, and this gun is
 * built from that memory, so neither the gun nor its precision assembler recipe is listed until the player has held the memory once.
 * Picking it up unlocks the recipe (the vanilla recipe toast shows the gun), and from then on JEI shows both. Optional: never loaded without JEI.
 */
@JeiPlugin
public final class ArsenalJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = SinguloArsenal.id("jei");
    /** Unlocked by data/singulo_arsenal/advancement/recipes/assembly_railgun.json when the memory enters the inventory. */
    private static final ResourceLocation RECIPE = SinguloArsenal.id("assembly_railgun");

    private static IJeiRuntime runtime;
    /** What JEI is showing now. Every item starts out listed. */
    private static boolean shown;
    private static boolean listening;

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime available) {
        runtime = available;
        shown = true;
        if (!listening) {
            NeoForge.EVENT_BUS.addListener(ArsenalJeiPlugin::tick);
            listening = true;
        }
        reconcile();
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
    }

    private static void tick(ClientTickEvent.Post event) {
        reconcile();
    }

    private static void reconcile() {
        var mc = Minecraft.getInstance();
        if (runtime == null) return;
        // Without a player there is no recipe book to ask; keep it hidden.
        boolean unlocked = mc.player != null && mc.player.getRecipeBook().contains(RECIPE);
        if (unlocked != shown) show(mc, unlocked);
    }

    private static void show(Minecraft mc, boolean show) {
        List<ItemStack> gun = List.of(new ItemStack(ArsenalItems.ASSEMBLY_RAILGUN.get()));
        if (show) runtime.getIngredientManager().addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, gun);
        else runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, gun);
        // The recipe also shows up under the uses of its other ingredients, so it is hidden as well, not just the gun. It lives in
        // Singulo's precision assembler category; every category is searched so a renamed one cannot leak it.
        if (mc.level != null) runtime.getRecipeManager().createRecipeCategoryLookup().includeHidden().get()
                .forEach(category -> toggle(category.getRecipeType(), show, mc));
        shown = show;
    }

    private static <T> void toggle(RecipeType<T> type, boolean show, Minecraft mc) {
        var manager = runtime.getRecipeManager();
        List<T> ours = manager.createRecipeLookup(type).includeHidden().get().filter(recipe -> makesRailgun(recipe, mc)).toList();
        if (ours.isEmpty()) return;
        if (show) manager.unhideRecipes(type, ours);
        else manager.hideRecipes(type, ours);
    }

    private static boolean makesRailgun(Object entry, Minecraft mc) {
        Object value = entry instanceof RecipeHolder<?> holder ? holder.value() : entry;
        return value instanceof Recipe<?> recipe && mc.level != null
                && recipe.getResultItem(mc.level.registryAccess()).is(ArsenalItems.ASSEMBLY_RAILGUN.get());
    }
}

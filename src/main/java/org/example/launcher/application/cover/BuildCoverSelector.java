package org.example.launcher.application.cover;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModdedProfile;

/**
 * Подбирает обложку сборки по смыслу, а не случайно.
 * <p>
 * Vanilla-сборки получают пейзаж с шейдерами, связанный с версией
 * Minecraft (1.19 — джунгли и пещеры, 1.20 — сакура, 1.16 — Багровый
 * лес и т.д.). Мод-сборки получают красивый shader-пейзаж: сначала по
 * ключевым словам названия («Create», «SkyFactory», «DawnCraft»,
 * «зима», «незер»), иначе — из набора, подобранного под загрузчик.
 * Внутри выбранного набора соблюдается равномерность и запрет
 * повторов с соседними карточками.
 */
public final class BuildCoverSelector {

    private static final Pattern VERSION = Pattern.compile(
            "^(\\d+)\\.(\\d+)(?:\\.(\\d+))?");

    /** Обложки для Vanilla, если версию не удалось распознать. */
    private static final List<String> GENERIC_VANILLA = List.of(
            "sunlit-valley", "lake-sunrise", "misty-summit", "golden-hills",
            "sunlit-forest", "sakura-summit");

    /** Все обложки библиотеки: 35 пейзажей с шейдерами и 5 обложек загрузчиков. */
    private static final List<String> BEAUTIFUL = List.of(
            "sakura-summit", "cherry-ridge", "autumn-lake", "autumn-peaks",
            "golden-valley", "sunlit-forest", "deep-forest", "spruce-forest",
            "firefly-forest", "misty-jungle", "jungle-lagoon",
            "terraced-meadow", "golden-hills", "rainbow-hills",
            "misty-hills", "misty-canopy", "sky-islands", "misty-summit",
            "rocky-peaks", "canyon-river", "mesa-canyon", "badlands-coast",
            "sunlit-valley", "lake-sunrise", "golden-lake", "foggy-lake",
            "cavern-falls", "ocean-sunset", "coral-reef", "dusk-ridge",
            "castle-sunset", "castle-lake", "sunlit-village", "aurora-night",
            "crimson-forest", "forge-anvil", "neoforge-fox", "fabric-loom",
            "quilt-patchwork", "modrinth-grove");

    /** Наборы под загрузчик: близкие по настроению shader-пейзажи. */
    private static final List<String> FABRIC_COVERS = List.of(
            "fabric-loom", "sakura-summit", "cherry-ridge", "sunlit-forest",
            "terraced-meadow", "golden-valley", "lake-sunrise", "misty-hills",
            "rainbow-hills", "firefly-forest", "jungle-lagoon", "golden-lake",
            "sunlit-village", "aurora-night", "sky-islands", "coral-reef");

    private static final List<String> FORGE_COVERS = List.of(
            "forge-anvil", "autumn-peaks", "mesa-canyon", "crimson-forest",
            "badlands-coast", "cavern-falls", "rocky-peaks", "canyon-river",
            "dusk-ridge", "castle-sunset", "spruce-forest", "golden-hills",
            "foggy-lake", "sky-islands", "coral-reef", "castle-lake");

    private static final List<String> NEOFORGE_COVERS = List.of(
            "neoforge-fox", "spruce-forest", "aurora-night", "misty-summit",
            "rocky-peaks", "sky-islands", "deep-forest", "firefly-forest",
            "golden-lake", "ocean-sunset", "castle-sunset", "crimson-forest",
            "cavern-falls", "badlands-coast", "coral-reef", "foggy-lake");

    private static final List<String> QUILT_COVERS = List.of(
            "quilt-patchwork", "sakura-summit", "cherry-ridge",
            "rainbow-hills", "golden-valley", "sunlit-forest",
            "terraced-meadow", "firefly-forest", "misty-jungle",
            "golden-hills", "lake-sunrise", "sunlit-village", "sky-islands",
            "aurora-night", "coral-reef", "misty-hills");

    private static final List<String> MODRINTH_COVERS = List.of(
            "modrinth-grove", "jungle-lagoon", "misty-jungle",
            "terraced-meadow", "misty-canopy", "deep-forest",
            "rainbow-hills", "cavern-falls", "ocean-sunset", "coral-reef",
            "sky-islands", "aurora-night", "spruce-forest", "sakura-summit",
            "lake-sunrise", "golden-valley");

    private static final List<Theme> THEMES = List.of(
            new Theme(List.of("neoforge", "неофордж"),
                    List.of("neoforge-fox", "forge-anvil", "misty-summit",
                            "dusk-ridge")),
            new Theme(List.of("forge", "кузн", "наковальн"),
                    List.of("forge-anvil", "mesa-canyon", "cavern-falls",
                            "crimson-forest")),
            new Theme(List.of("fabric", "loom", "ткац"),
                    List.of("fabric-loom", "sakura-summit", "sunlit-forest",
                            "terraced-meadow")),
            new Theme(List.of("quilt", "patchwork", "лоскут"),
                    List.of("quilt-patchwork", "rainbow-hills",
                            "cherry-ridge", "golden-valley")),
            new Theme(List.of("modrinth", "модринт"),
                    List.of("modrinth-grove", "misty-jungle",
                            "jungle-lagoon", "cavern-falls")),
            new Theme(List.of("redstone", "редстоун"),
                    List.of("mesa-canyon", "cavern-falls", "crimson-forest",
                            "badlands-coast")),
            new Theme(List.of("bee", "bees", "buzzy", "пчел", "пчёл"),
                    List.of("golden-valley", "rainbow-hills",
                            "sakura-summit", "terraced-meadow")),
            new Theme(List.of("frostburn"),
                    List.of("aurora-night", "misty-summit", "spruce-forest",
                            "foggy-lake")),
            new Theme(List.of("scary", "жутк", "страш"),
                    List.of("firefly-forest", "misty-jungle",
                            "crimson-forest", "dusk-ridge")),
            new Theme(List.of("nether", "hell", "inferno", "blaze",
                    "ember", "magma", "ад", "пекл", "огн"),
                    List.of("crimson-forest", "mesa-canyon", "badlands-coast",
                            "cavern-falls")),
            new Theme(List.of("end", "ender", "void", "dragon", "энд",
                    "край"),
                    List.of("sky-islands", "aurora-night", "dusk-ridge",
                            "misty-canopy")),
            new Theme(List.of("winter", "snow", "ice", "frost", "frozen",
                    "christmas", "xmas", "зим", "снег", "лед", "лёд",
                    "мороз", "рождеств"),
                    List.of("aurora-night", "spruce-forest", "misty-summit",
                            "foggy-lake")),
            new Theme(List.of("cherry", "sakura", "blossom", "сакур",
                    "вишн", "черешн"),
                    List.of("sakura-summit", "cherry-ridge", "golden-valley",
                            "rainbow-hills")),
            new Theme(List.of("garden", "flower", "bloom", "spring",
                    "meadow", "flora", "сад", "цвет", "весн", "луг"),
                    List.of("terraced-meadow", "golden-valley",
                            "rainbow-hills", "cherry-ridge")),
            new Theme(List.of("ocean", "aquatic", "water", "reef",
                    "marine", "underwater", "океан", "мор", "вод", "риф"),
                    List.of("ocean-sunset", "coral-reef", "foggy-lake",
                            "lake-sunrise")),
            new Theme(List.of("cave", "cavern", "underground", "deep",
                    "mineshaft", "mine", "sculk", "lush", "warden",
                    "пещер", "подзем", "шахт", "глубин"),
                    List.of("cavern-falls", "misty-jungle",
                            "firefly-forest", "crimson-forest")),
            new Theme(List.of("night", "dark", "shadow", "horror", "moon",
                    "ноч", "темн", "лун", "ужас"),
                    List.of("aurora-night", "firefly-forest", "dusk-ridge",
                            "castle-lake")),
            new Theme(List.of("mountain", "peak", "cliff", "alpine",
                    "summit", "горн", "горы", "гора", "горный", "вершин",
                    "скал"),
                    List.of("misty-summit", "rocky-peaks", "sky-islands",
                            "autumn-peaks")),
            new Theme(List.of("forest", "woods", "woodland", "taiga",
                    "grove", "autumn", "fall", "лес", "тайг", "осен",
                    "рощ"),
                    List.of("sunlit-forest", "spruce-forest", "autumn-lake",
                            "deep-forest", "misty-jungle")),
            new Theme(List.of("skyblock", "skyfactory", "oneblock",
                    "скайблок", "скайфактор"),
                    List.of("sky-islands", "misty-canopy", "aurora-night",
                            "dusk-ridge")),
            new Theme(List.of("sky", "island", "floating", "aether",
                    "cloud", "heaven", "неб", "остров", "парящ", "облак"),
                    List.of("sky-islands", "misty-canopy", "aurora-night",
                            "dusk-ridge")),
            new Theme(List.of("sunset", "dawn", "dusk", "evening",
                    "twilight", "закат", "рассвет", "сумерк"),
                    List.of("dusk-ridge", "golden-hills", "ocean-sunset",
                            "golden-lake")),
            new Theme(List.of("castle", "medieval", "kingdom", "fortress",
                    "palace", "knight", "замок", "средневек", "королевств",
                    "крепост", "рыцар"),
                    List.of("castle-sunset", "castle-lake", "sunlit-village",
                            "dusk-ridge")),
            new Theme(List.of("mushroom", "fungi", "mycelium", "гриб",
                    "мицел"),
                    List.of("misty-jungle", "firefly-forest", "deep-forest",
                            "aurora-night")),
            new Theme(List.of("village", "town", "colony", "settlement",
                    "city", "дерев", "поселен", "город"),
                    List.of("sunlit-village", "sunlit-valley", "castle-lake",
                            "terraced-meadow")),
            new Theme(List.of("mangrove", "swamp", "marsh", "мангр",
                    "болот"),
                    List.of("foggy-lake", "misty-jungle", "firefly-forest",
                            "lake-sunrise")),
            new Theme(List.of("copper", "медн"),
                    List.of("autumn-peaks", "mesa-canyon", "dusk-ridge",
                            "badlands-coast")),
            new Theme(List.of("tech", "industrial", "factory", "machine",
                    "create", "engineering", "automation", "mechanism",
                    "reactor", "тех", "завод", "фабрик", "машин", "индустр",
                    "механизм"),
                    List.of("mesa-canyon", "cavern-falls", "badlands-coast",
                            "castle-sunset")),
            new Theme(List.of("magic", "arcane", "wizard", "sorcery",
                    "enchant", "ancient", "ruins", "temple", "ritual",
                    "vault", "маги", "чар", "волшеб", "древн", "руин",
                    "храм"),
                    List.of("cavern-falls", "sky-islands", "aurora-night",
                            "sunlit-valley")),
            new Theme(List.of("cats", "pandas", "animal", "pet", "zoo",
                    "cobblemon", "pixelmon", "кошк", "панд", "животн",
                    "питомц"),
                    List.of("golden-valley", "terraced-meadow",
                            "sunlit-forest", "rainbow-hills")),
            new Theme(List.of("adventure", "survival", "hardcore", "rpg",
                    "quest", "dungeon", "rlcraft", "приключ", "выжив",
                    "хардкор", "квест", "подземел"),
                    List.of("misty-summit", "sunlit-valley", "canyon-river",
                            "castle-sunset")),
            new Theme(List.of("ftb", "atm", "allthemods"),
                    List.of("mesa-canyon", "cavern-falls", "sky-islands",
                            "autumn-peaks")),
            new Theme(List.of("bedrock", "бедрок"),
                    List.of("sunlit-valley", "lake-sunrise", "sakura-summit",
                            "misty-summit")));

    private BuildCoverSelector() {
    }

    /** Основной набор обложек для сборки (по версии или тематике). */
    public static List<String> preferred(ModdedProfile profile) {
        if (profile == null) {
            return BEAUTIFUL;
        }
        return preferred(profile.name(), profile.loaderType(),
                profile.minecraftVersion(), profile.isVanilla());
    }

    /** Основной набор обложек по явным полям сборки. */
    public static List<String> preferred(String name, ModLoaderType loader,
                                         String minecraftVersion,
                                         boolean vanilla) {
        if (vanilla) {
            return valid(vanillaCovers(minecraftVersion));
        }
        List<String> themed = themed(name);
        return valid(themed.isEmpty() ? loaderCovers(loader) : themed);
    }

    /** Запасной набор, если основной целиком занят соседями. */
    public static List<String> fallback(String name, ModLoaderType loader,
                                        String minecraftVersion,
                                        boolean vanilla) {
        if (vanilla) {
            return valid(merge(GENERIC_VANILLA, BEAUTIFUL));
        }
        return valid(merge(loaderCovers(loader), BEAUTIFUL));
    }

    /** Запасной набор для конкретной сборки. */
    public static List<String> fallback(ModdedProfile profile) {
        if (profile == null) {
            return BEAUTIFUL;
        }
        return fallback(profile.name(), profile.loaderType(),
                profile.minecraftVersion(), profile.isVanilla());
    }

    /**
     * Выбирает обложку из основного набора: минимально используемую и
     * не совпадающую с соседними карточками.
     */
    public static String pick(ModdedProfile profile,
                              Map<String, Integer> usage,
                              Set<String> forbiddenNeighbors,
                              Random random) {
        List<String> primary = filter(preferred(profile), forbiddenNeighbors);
        if (!primary.isEmpty()) {
            return leastUsed(primary, usage, random);
        }
        List<String> backup = filter(fallback(profile), forbiddenNeighbors);
        if (!backup.isEmpty()) {
            return leastUsed(backup, usage, random);
        }
        List<String> all = filter(allIds(), forbiddenNeighbors);
        return leastUsed(all.isEmpty() ? allIds() : all, usage, random);
    }

    /**
     * Стабильная обложка для серверной карточки: тот же id всегда даёт
     * ту же картинку, но выбор учитывает версию, загрузчик и название.
     */
    public static String stableId(String seed, String name,
                                  ModLoaderType loader,
                                  String minecraftVersion,
                                  boolean vanilla) {
        List<String> primary = preferred(name, loader, minecraftVersion,
                vanilla);
        if (primary.isEmpty()) {
            primary = fallback(name, loader, minecraftVersion, vanilla);
        }
        if (primary.isEmpty()) {
            primary = allIds();
        }
        String key = seed == null ? (name == null ? "" : name) : seed;
        return primary.get(Math.floorMod(key.hashCode(), primary.size()));
    }

    /** Обложки, связанные с версией Minecraft для Vanilla. */
    static List<String> vanillaCovers(String minecraftVersion) {
        int[] version = parseVersion(minecraftVersion);
        if (version == null || version[0] != 1) {
            return GENERIC_VANILLA;
        }
        int minor = version[1];
        int patch = version[2];
        if (minor >= 22) {
            return List.of("misty-summit", "sakura-summit", "golden-valley",
                    "sunlit-forest", "lake-sunrise");
        }
        return switch (minor) {
            case 21 -> patch >= 9
                    ? List.of("mesa-canyon", "cavern-falls", "sky-islands",
                            "misty-summit", "sunlit-valley")
                    : patch >= 6
                    ? List.of("sky-islands", "misty-summit", "sunlit-valley",
                            "golden-valley", "dusk-ridge")
                    : patch == 5
                    ? List.of("golden-valley", "sakura-summit",
                            "terraced-meadow", "sunlit-forest",
                            "rainbow-hills")
                    : patch == 4
                    ? List.of("terraced-meadow", "sakura-summit",
                            "golden-valley", "sunlit-forest",
                            "firefly-forest")
                    : List.of("cavern-falls", "sakura-summit",
                            "crimson-forest", "misty-summit", "sunlit-valley");
            case 20 -> List.of("sakura-summit", "cherry-ridge",
                    "sunlit-village", "sunlit-forest", "golden-hills",
                    "misty-summit");
            case 19 -> List.of("misty-jungle", "jungle-lagoon",
                    "cavern-falls", "firefly-forest", "foggy-lake",
                    "misty-summit");
            case 18 -> List.of("cavern-falls", "misty-summit", "lake-sunrise",
                    "sunlit-forest", "golden-hills");
            case 17 -> List.of("cavern-falls", "misty-summit", "sunlit-forest",
                    "lake-sunrise", "dusk-ridge");
            case 16 -> List.of("crimson-forest");
            case 15 -> List.of("golden-valley", "sunlit-forest", "autumn-lake",
                    "golden-hills", "misty-summit", "coral-reef");
            case 14 -> List.of("sunlit-village", "golden-valley",
                    "sunlit-forest", "golden-hills", "coral-reef",
                    "lake-sunrise");
            case 13 -> List.of("ocean-sunset", "coral-reef", "foggy-lake",
                    "lake-sunrise", "sunlit-forest");
            case 12 -> List.of("lake-sunrise", "autumn-lake", "sunlit-forest",
                    "golden-hills", "misty-summit");
            case 11 -> List.of("castle-sunset", "sunlit-forest",
                    "spruce-forest", "firefly-forest", "autumn-lake");
            case 10 -> List.of("aurora-night", "misty-summit", "foggy-lake",
                    "spruce-forest", "sunlit-forest");
            case 9 -> List.of("sky-islands", "dusk-ridge", "misty-summit",
                    "golden-hills", "lake-sunrise");
            case 8 -> List.of("ocean-sunset", "foggy-lake", "sunlit-forest",
                    "golden-hills", "lake-sunrise");
            case 7 -> List.of("badlands-coast", "misty-summit",
                    "sunlit-forest", "ocean-sunset", "autumn-lake",
                    "golden-hills");
            case 6 -> List.of("dusk-ridge", "golden-hills", "sunlit-forest",
                    "misty-summit", "lake-sunrise");
            case 5 -> List.of("mesa-canyon", "autumn-peaks", "spruce-forest",
                    "misty-summit", "sunlit-forest", "lake-sunrise");
            case 4 -> patch >= 2
                    ? List.of("firefly-forest", "dusk-ridge", "sunlit-forest",
                            "autumn-lake", "misty-summit")
                    : List.of("dusk-ridge", "sunlit-forest", "autumn-lake",
                            "misty-summit", "lake-sunrise");
            default -> List.of("sunlit-valley", "lake-sunrise",
                    "misty-summit", "golden-hills", "sunlit-forest");
        };
    }

    /**
     * Обложка относится к обновлению Minecraft новее версии сборки
     * (например, Багровый лес из 1.16 на Vanilla 1.15). Такие старые
     * автоматические назначения нужно заменить на подходящие версии.
     */
    static boolean isAnachronistic(String minecraftVersion, String coverId) {
        int[] version = parseVersion(minecraftVersion);
        int[] introduced = introducedIn(coverId);
        if (version == null || version[0] != 1 || introduced == null) {
            return false;
        }
        if (version[1] != introduced[0]) {
            return version[1] < introduced[0];
        }
        return version[2] < introduced[1];
    }

    private static int[] introducedIn(String coverId) {
        if (coverId == null) {
            return null;
        }
        return switch (coverId) {
            case "firefly-forest" -> new int[]{4, 2};
            case "mesa-canyon" -> new int[]{5, 0};
            case "badlands-coast" -> new int[]{7, 0};
            case "sky-islands" -> new int[]{9, 0};
            case "aurora-night" -> new int[]{10, 0};
            case "castle-sunset" -> new int[]{11, 0};
            case "coral-reef" -> new int[]{13, 0};
            case "sunlit-village" -> new int[]{14, 0};
            case "crimson-forest" -> new int[]{16, 0};
            case "cavern-falls" -> new int[]{17, 0};
            case "misty-jungle", "jungle-lagoon" -> new int[]{19, 0};
            case "sakura-summit", "cherry-ridge" -> new int[]{20, 0};
            case "terraced-meadow" -> new int[]{21, 4};
            case "rainbow-hills" -> new int[]{21, 5};
            default -> null;
        };
    }

    private static List<String> loaderCovers(ModLoaderType loader) {
        if (loader == null) {
            return BEAUTIFUL;
        }
        return switch (loader) {
            case FABRIC -> FABRIC_COVERS;
            case FORGE -> FORGE_COVERS;
            case NEOFORGE -> NEOFORGE_COVERS;
            case QUILT -> QUILT_COVERS;
            case MODRINTH -> MODRINTH_COVERS;
            case VANILLA -> GENERIC_VANILLA;
        };
    }

    private static List<String> themed(String name) {
        if (name == null || name.isBlank()) {
            return List.of();
        }
        String[] tokens = name.toLowerCase(Locale.ROOT)
                .split("[^\\p{L}\\p{N}]+");
        for (Theme theme : THEMES) {
            for (String keyword : theme.keywords()) {
                for (String token : tokens) {
                    if (!token.isEmpty() && token.startsWith(keyword)) {
                        return theme.covers();
                    }
                }
            }
        }
        return List.of();
    }

    private static int[] parseVersion(String version) {
        if (version == null) {
            return null;
        }
        Matcher matcher = VERSION.matcher(version.trim());
        if (!matcher.find()) {
            return null;
        }
        int patch = matcher.group(3) == null
                ? 0 : Integer.parseInt(matcher.group(3));
        return new int[]{
                Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                patch};
    }

    private static String leastUsed(List<String> candidates,
                                    Map<String, Integer> usage,
                                    Random random) {
        int minimum = Integer.MAX_VALUE;
        List<String> best = new ArrayList<>();
        for (String id : candidates) {
            int used = usage.getOrDefault(id, 0);
            if (used < minimum) {
                minimum = used;
                best.clear();
                best.add(id);
            } else if (used == minimum) {
                best.add(id);
            }
        }
        return best.get(random == null ? 0 : random.nextInt(best.size()));
    }

    private static List<String> filter(List<String> ids,
                                       Set<String> forbidden) {
        if (forbidden == null || forbidden.isEmpty()) {
            return ids;
        }
        List<String> result = new ArrayList<>(ids.size());
        for (String id : ids) {
            if (!forbidden.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    private static List<String> merge(List<String> first, List<String> second) {
        LinkedHashSet<String> result = new LinkedHashSet<>(first);
        result.addAll(second);
        return List.copyOf(result);
    }

    private static List<String> valid(List<String> ids) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String id : ids) {
            if (BuildCoverCatalog.isLibraryId(id)) {
                result.add(id);
            }
        }
        return List.copyOf(result);
    }

    private static List<String> allIds() {
        List<String> ids = new ArrayList<>(BuildCoverCatalog.covers().size());
        for (BuildCoverCatalog.Cover cover : BuildCoverCatalog.covers()) {
            ids.add(cover.id());
        }
        return ids;
    }

    private record Theme(List<String> keywords, List<String> covers) {
    }
}

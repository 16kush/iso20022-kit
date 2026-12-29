package io.github._16kush.iso20022.core.diff;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

public final class VolatilePathConfig {
    public static final Set<String> DEFAULT_VOLATILE_LEAF_NAMES = Set.of(
        "MsgId", "CreDtTm", "UETR", "EndToEndId"
    );

    private static final String YAML_KEY_VOLATILE_PATHS = "volatilePaths";
    private static final Pattern INDEX_SUFFIX = Pattern.compile("\\[\\d+]");
    private static final VolatilePathConfig EMPTY = new VolatilePathConfig(Set.of());
    private static final VolatilePathConfig DEFAULTS = new VolatilePathConfig(DEFAULT_VOLATILE_LEAF_NAMES);

    private final Set<String> patterns;
    private final List<PathMatcher> matchers;

    private VolatilePathConfig(Set<String> patterns) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        List<PathMatcher> compiled = new ArrayList<>();
        for (String raw : patterns) {
            if (raw == null || raw.isBlank()) {
                throw new IllegalArgumentException("Volatile path pattern must not be null or blank");
            }
            String trimmed = raw.trim();
            if (normalized.add(trimmed)) {
                compiled.add(compile(trimmed));
            }
        }
        this.patterns = Collections.unmodifiableSet(normalized);
        this.matchers = List.copyOf(compiled);
    }

    public static VolatilePathConfig empty() {
        return EMPTY;
    }

    public static VolatilePathConfig defaults() {
        return DEFAULTS;
    }

    public static VolatilePathConfig of(Collection<String> patterns) {
        Objects.requireNonNull(patterns, "patterns");
        if (patterns.isEmpty()) {
            return EMPTY;
        }
        return new VolatilePathConfig(new LinkedHashSet<>(patterns));
    }

    public static VolatilePathConfig fromYaml(Path yamlPath) {
        Objects.requireNonNull(yamlPath, "yamlPath");
        try {
            return fromYaml(Files.readString(yamlPath, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read volatile path YAML: " + yamlPath, e);
        }
    }

    public static VolatilePathConfig fromYaml(String yamlContent) {
        Objects.requireNonNull(yamlContent, "yamlContent");
        if (yamlContent.isBlank()) {
            return EMPTY;
        }
        LoaderOptions loaderOptions = new LoaderOptions();
        loaderOptions.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new SafeConstructor(loaderOptions));
        Object loaded = yaml.load(yamlContent);
        if (loaded == null) {
            return EMPTY;
        }
        if (!(loaded instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException(
                "Volatile path YAML must be a mapping containing optional '" + YAML_KEY_VOLATILE_PATHS + "'"
            );
        }
        for (Object key : map.keySet()) {
            if (!(key instanceof String keyName) || !YAML_KEY_VOLATILE_PATHS.equals(keyName)) {
                throw new IllegalArgumentException("Unknown top-level key in volatile path YAML: " + key);
            }
        }
        Object rawList = map.get(YAML_KEY_VOLATILE_PATHS);
        if (rawList == null) {
            return EMPTY;
        }
        if (!(rawList instanceof List<?> list)) {
            throw new IllegalArgumentException("'" + YAML_KEY_VOLATILE_PATHS + "' must be a list of strings");
        }
        List<String> parsed = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof String pattern) || pattern.isBlank()) {
                throw new IllegalArgumentException(
                    "Each entry in '" + YAML_KEY_VOLATILE_PATHS + "' must be a non-blank string"
                );
            }
            parsed.add(pattern);
        }
        return of(parsed);
    }

    public Set<String> patterns() {
        return patterns;
    }

    public VolatilePathConfig mergedWith(Collection<String> extraPatterns) {
        Objects.requireNonNull(extraPatterns, "extraPatterns");
        if (extraPatterns.isEmpty()) {
            return this;
        }
        LinkedHashSet<String> merged = new LinkedHashSet<>(this.patterns);
        merged.addAll(extraPatterns);
        return new VolatilePathConfig(merged);
    }

    public boolean isVolatile(String path) {
        if (path == null || path.isEmpty() || matchers.isEmpty()) {
            return false;
        }
        for (PathMatcher matcher : matchers) {
            if (matcher.matches(path)) {
                return true;
            }
        }
        return false;
    }

    private static PathMatcher compile(String pattern) {
        if (pattern.indexOf('*') >= 0) {
            Pattern regex = compileWildcard(pattern);
            return path -> regex.matcher(path).matches();
        }
        if (pattern.startsWith("/")) {
            return path -> path.equals(pattern);
        }
        if (pattern.indexOf('/') < 0) {
            if (pattern.indexOf('[') >= 0) {
                return path -> path.equals(pattern) || path.endsWith("/" + pattern);
            }
            Pattern leafRegex = Pattern.compile("(?:^|.*/)" + Pattern.quote(pattern) + "(?:\\[\\d+])?$");
            return path -> leafRegex.matcher(path).matches();
        }
        if (pattern.indexOf('[') >= 0) {
            return path -> path.equals(pattern) || path.endsWith("/" + pattern);
        }
        return path -> {
            String unindexed = INDEX_SUFFIX.matcher(path).replaceAll("");
            return unindexed.equals(pattern) || unindexed.endsWith("/" + pattern);
        };
    }

    private static Pattern compileWildcard(String pattern) {
        StringBuilder regex = new StringBuilder();
        int i = 0;
        if (pattern.startsWith("**/")) {
            regex.append("^(?:.*/)?");
            i = 3;
        } else {
            regex.append(pattern.startsWith("/") ? "^" : "(?:^|.*/)");
        }
        while (i < pattern.length()) {
            if (pattern.startsWith("[*]", i)) {
                regex.append("\\[\\d+]");
                i += 3;
            } else if (pattern.startsWith("**/", i)) {
                regex.append("(?:.*/)?");
                i += 3;
            } else if (pattern.startsWith("**", i)) {
                regex.append(".*");
                i += 2;
            } else if (pattern.charAt(i) == '*') {
                regex.append("[^/]*");
                i++;
            } else {
                int start = i;
                while (i < pattern.length()
                    && pattern.charAt(i) != '*'
                    && !pattern.startsWith("[*]", i)) {
                    i++;
                }
                regex.append(Pattern.quote(pattern.substring(start, i)));
            }
        }
        regex.append('$');
        return Pattern.compile(regex.toString());
    }

    @FunctionalInterface
    private interface PathMatcher {
        boolean matches(String path);
    }
}

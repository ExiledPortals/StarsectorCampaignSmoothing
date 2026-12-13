package campaignsmoothing.agent;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

final class ModClassIndex {

    private static final String JAR_SUFFIX = ".jar";
    private static final String CLASS_SUFFIX = ".class";
    private static final String SOURCE_SUFFIX = ".java";
    private static final Set<String> ART_FOLDERS = Set.of("graphics", "sounds", "music");

    private final Map<String, String> modByTopLevelClass;

    ModClassIndex(Map<String, String> modByTopLevelClass) {
        this.modByTopLevelClass = modByTopLevelClass;
    }

    static ModClassIndex fromEnabledMods(String enabledMods) {
        Map<String, String> modByTopLevelClass = new HashMap<>();
        for (String modLine : enabledMods.split("\n")) {
            int separator = modLine.indexOf('\t');
            if (separator > 0) {
                indexModFolder(modLine.substring(0, separator).trim(), Path.of(modLine.substring(separator + 1)),
                        modByTopLevelClass);
            }
        }
        return new ModClassIndex(modByTopLevelClass);
    }

    String modOf(String className) {
        return modByTopLevelClass.get(topLevelClassName(className));
    }

    static String topLevelClassName(String className) {
        int nestedMarker = className.indexOf('$');
        return nestedMarker < 0 ? className : className.substring(0, nestedMarker);
    }

    private static void indexModFolder(String modName, Path modFolder, Map<String, String> modByTopLevelClass) {
        if (!Files.isDirectory(modFolder)) {
            return;
        }
        try {
            Files.walkFileTree(modFolder, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes attributes) {
                    boolean artFolder = modFolder.equals(folder.getParent())
                            && ART_FOLDERS.contains(folder.getFileName().toString());
                    return artFolder ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    String fileName = file.getFileName().toString();
                    if (fileName.endsWith(JAR_SUFFIX)) {
                        indexJar(modName, file, modByTopLevelClass);
                    } else if (fileName.endsWith(SOURCE_SUFFIX)) {
                        String relativeSource = modFolder.relativize(file).toString().replace('\\', '/');
                        modByTopLevelClass.putIfAbsent(classNameOf(relativeSource, SOURCE_SUFFIX), modName);
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException failure) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignoredUnreadableFolder) {
            return;
        }
    }

    private static void indexJar(String modName, Path jar, Map<String, String> modByTopLevelClass) {
        try (JarFile jarFile = new JarFile(jar.toFile())) {
            Enumeration<JarEntry> entries = jarFile.entries();
            while (entries.hasMoreElements()) {
                String entryName = entries.nextElement().getName();
                if (entryName.endsWith(CLASS_SUFFIX) && !entryName.endsWith("module-info.class")) {
                    modByTopLevelClass.putIfAbsent(topLevelClassName(classNameOf(entryName, CLASS_SUFFIX)), modName);
                }
            }
        } catch (IOException | RuntimeException ignoredUnreadableJar) {
            return;
        }
    }

    private static String classNameOf(String relativePath, String suffix) {
        return relativePath.substring(0, relativePath.length() - suffix.length()).replace('/', '.');
    }
}

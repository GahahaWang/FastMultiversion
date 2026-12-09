package cc.gahaha.fastmultiversion.intellij;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.roots.ProjectRootModificationTracker;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.SyntaxTraverser;
import com.intellij.psi.util.CachedValue;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.util.containers.TreeTraversal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * The IDE's Java errors in code that runs in the active version, against those of the build of that version. The
 * IDE checks the file with the code of every version in it: a field declared once per version has the type of the
 * first declaration, and in {@code node(Mc.range("[26.2,)") ? text() : number())} both arms take part in
 * inferring node's type. The build of the active version has neither; its {@link VersionViews view} does the same.
 */
final class ActiveVersionErrors {
    private static final Logger LOG = Logger.getInstance(ActiveVersionErrors.class);
    private static final Key<CachedValue<Map<Boolean, Optional<Errors>>>> ERRORS = Key.create("multiversion.activeVersionErrors");

    /** The Java errors of a copy of the file, as the IDE reports them, and where the active version's view has errors. */
    private record Errors(Set<Error> inFile, List<TextRange> inBuild) {
    }

    private record Error(int start, int end, String description) {
    }

    private ActiveVersionErrors() {
    }

    /**
     * Whether {@code info}, an error that the IDE reports in code that runs in the active version, is a Java error
     * that the build of that version does not have there: it only comes from the code of other versions.
     */
    static boolean isOnlyInTheIde(MultiversionProject.State state, PsiJavaFile file, HighlightInfo info) {
        if (info.getDescription() == null) {
            return false;
        }
        // Computed apart from the cached value, which only keeps it: it depends on the setup, not only on the file.
        Map<Boolean, Optional<Errors>> cache = CachedValuesManager.getCachedValue(file, ERRORS, () ->
                CachedValueProvider.Result.create(new ConcurrentHashMap<>(), PsiModificationTracker.getInstance(file.getProject()),
                        ProjectRootModificationTracker.getInstance(file.getProject()),
                        MultiversionProject.getInstance(file.getProject()).tracker()));
        Errors errors = cache.computeIfAbsent(true, ignored -> Optional.ofNullable(errors(state, file))).orElse(null);
        if (errors == null || !errors.inFile().contains(new Error(info.getStartOffset(), info.getEndOffset(), info.getDescription()))) {
            return false;
        }
        TextRange range = TextRange.create(info.getStartOffset(), info.getEndOffset());
        return errors.inBuild().stream().noneMatch(error -> error.intersectsStrict(range) || error.getStartOffset() == range.getStartOffset());
    }

    /** {@code null} if the file has no code of other versions (the IDE checks it as the build does) or cannot be checked. */
    private static @Nullable Errors errors(MultiversionProject.State state, PsiJavaFile file) {
        PsiJavaFile view = VersionViews.of(state, file, state.active());
        if (view == null || view.getText().equals(file.getText())) {
            return null;
        }
        PsiJavaFile copy = VersionViews.copy(file);
        List<HighlightInfo> inFile;
        List<HighlightInfo> inBuild;
        try {
            inFile = copy == null ? null : JavaErrors.of(copy, elements(copy));
            inBuild = JavaErrors.of(view, elements(view));
        } catch (ProcessCanceledException e) {
            throw e;
        } catch (RuntimeException e) {
            // The IDE's Java checks are not made for files outside the editor: then the IDE's errors stay.
            LOG.warn("cannot check " + file.getName() + " as the build of Minecraft " + state.name(state.active()), e);
            return null;
        }
        if (inFile == null || inBuild == null) {
            return null;
        }
        Set<Error> fileErrors = new HashSet<>();
        for (HighlightInfo info : inFile) {
            fileErrors.add(new Error(info.getStartOffset(), info.getEndOffset(), info.getDescription()));
        }
        return new Errors(fileErrors, inBuild.stream().map(info -> TextRange.create(info.getStartOffset(), info.getEndOffset())).toList());
    }

    /** The elements of {@code file}, children first, as the IDE visits them. */
    private static List<PsiElement> elements(PsiJavaFile file) {
        return SyntaxTraverser.psiTraverser(file).traverse(TreeTraversal.POST_ORDER_DFS).filter(e -> e != file).toList();
    }
}

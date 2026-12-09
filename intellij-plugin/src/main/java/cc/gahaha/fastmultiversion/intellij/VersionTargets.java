package cc.gahaha.fastmultiversion.intellij;

import com.intellij.psi.JavaResolveResult;
import com.intellij.psi.PsiCall;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiIdentifier;
import com.intellij.psi.PsiJavaCodeReferenceElement;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiMember;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiNameIdentifierOwner;
import com.intellij.psi.ResolveResult;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * What a name refers to, for navigation and documentation, where the IDE's own answer is wrong: in code that
 * does not run in the active version, resolved in the {@link VersionViews view} of the newest version it runs
 * in; in active code, a name only other versions have (e.g. an import of a class the active version lacks) in
 * the newest of them, and a call that the IDE finds ambiguous between {@link Twins twins} for several versions
 * or a name it resolves to the twin of other versions.
 */
final class VersionTargets {
    private VersionTargets() {
    }

    /**
     * The targets of the reference whose name is {@code leaf}, in the version the code runs in; empty if the
     * code runs in the active version and the name resolves there (the IDE's own resolution is right), or the
     * version has no view.
     */
    static List<PsiElement> of(@Nullable PsiElement leaf) {
        if (!(leaf instanceof PsiIdentifier) || !(leaf.getContainingFile() instanceof PsiJavaFile file)
                || !(leaf.getParent() instanceof PsiJavaCodeReferenceElement reference) || reference.getReferenceNameElement() != leaf) {
            return List.of();
        }
        MultiversionProject.State state = MultiversionProject.getInstance(file.getProject()).state();
        if (state == null) {
            return List.of();
        }
        Guards guards = new Guards(state.db());
        long guard = guards.of(reference);
        if (guard != 0 && (guard & state.activeBit()) != 0) {
            // Active code. A name that the active version does not have but other versions do, such as an import
            // of a class that only older versions have: in the newest of those versions.
            if (reference.multiResolve(false).length == 0) {
                OtherVersions.Found found = OtherVersions.inOtherVersions(reference, state.db(), state.active());
                return found == null ? List.of() : in(state, file, reference, MultiversionProject.State.newest(found.versions()));
            }
            // Otherwise only twins for several versions: a call that the IDE finds ambiguous between them, and a
            // name that it resolves to the first of them, which the active version does not have.
            PsiMethod method = reference.getParent() instanceof PsiCall call ? Twins.activeCandidate(call, guards, state.activeBit()) : null;
            if (method != null) {
                return List.of(method);
            }
            PsiMember twin = reference.resolve() instanceof PsiMember member ? Twins.activeTwin(member, guards, state.activeBit()) : null;
            return twin == null ? List.of() : List.of(twin);
        }
        if (guard == 0) {
            return List.of();
        }
        return in(state, file, reference, MultiversionProject.State.newest(guard));
    }

    /**
     * The declaration whose name is {@code leaf}, if it does not run in the active version: its counterpart in the
     * view of the newest version it runs in (e.g. 26.3.4 for {@code @Mc.Is("(,26.4)")}), whose types are that
     * version's. {@code null} for any other name, or if the version has no view.
     */
    static @Nullable PsiElement declarationInItsVersion(@Nullable PsiElement leaf) {
        if (!(leaf instanceof PsiIdentifier) || !(leaf.getContainingFile() instanceof PsiJavaFile file)
                || !(leaf.getParent() instanceof PsiNameIdentifierOwner declaration) || declaration.getNameIdentifier() != leaf) {
            return null;
        }
        MultiversionProject.State state = MultiversionProject.getInstance(file.getProject()).state();
        if (state == null) {
            return null;
        }
        long guard = new Guards(state.db()).of(declaration);
        if (guard == 0 || (guard & state.activeBit()) != 0) {
            return null;
        }
        PsiJavaFile view = VersionViews.of(state, file.getOriginalFile() instanceof PsiJavaFile original ? original : file,
                MultiversionProject.State.newest(guard));
        return view == null ? null : VersionViews.counterpart(declaration, view);
    }

    /** The targets of {@code reference} resolved in the view of {@code version}; empty if it has no view. */
    private static List<PsiElement> in(MultiversionProject.State state, PsiJavaFile file, PsiJavaCodeReferenceElement reference,
                                       int version) {
        PsiJavaFile view = VersionViews.of(state, file.getOriginalFile() instanceof PsiJavaFile original ? original : file, version);
        PsiJavaCodeReferenceElement inView = view == null ? null : VersionViews.counterpart(reference, view);
        if (inView == null) {
            return List.of();
        }
        JavaResolveResult resolved = inView.advancedResolve(false);
        List<PsiElement> targets = new ArrayList<>();
        if (resolved.getElement() != null) {
            add(targets, resolved.getElement(), view, file);
        } else {
            for (ResolveResult candidate : inView.multiResolve(false)) {
                add(targets, candidate.getElement(), view, file);
            }
        }
        return targets;
    }

    /** Adds {@code target}, with declarations in the view itself replaced by those in the file. */
    private static void add(List<PsiElement> targets, @Nullable PsiElement target, PsiJavaFile view, PsiJavaFile file) {
        if (target != null && target.getContainingFile() == view) {
            target = VersionViews.counterpart(target, file);
        }
        if (target != null) {
            targets.add(target);
        }
    }

    /** The identifier at {@code offset}, or the one just before it (a caret at the end of a name). */
    static @Nullable PsiElement identifierAt(PsiElement file, int offset) {
        PsiElement at = file.findElementAt(offset);
        if (!(at instanceof PsiIdentifier) && offset > 0) {
            PsiElement before = file.findElementAt(offset - 1);
            if (before instanceof PsiIdentifier) {
                return before;
            }
        }
        return at;
    }
}

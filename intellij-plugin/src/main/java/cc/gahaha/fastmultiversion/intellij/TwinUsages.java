package cc.gahaha.fastmultiversion.intellij;

import com.intellij.codeInsight.AnnotationUtil;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiIdentifier;
import com.intellij.psi.PsiJavaCodeReferenceElement;
import com.intellij.psi.PsiMember;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiNamedElement;
import com.intellij.psi.ResolveResult;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.PsiSearchHelper;
import com.intellij.psi.search.SearchScope;
import com.intellij.psi.search.UsageSearchContext;
import com.intellij.psi.util.CachedValue;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jetbrains.annotations.Nullable;

/**
 * The usages of {@link Twins twins}. The IDE resolves a name of a field or class declared once per version to the
 * first of them, and a call of a method declared once per version to none: it counts every use for one twin and
 * none for the others. The build of a version only has the twin of that version, so a name uses each twin whose
 * versions it runs in: in {@code Mc.range("[26.4,)") ? ALL : cast(ALL)}, the first {@code ALL} is the one for
 * 26.4 and later, the second the one for the versions before.
 */
final class TwinUsages {
    private static final Key<CachedValue<Optional<Usages>>> USAGES = Key.create("multiversion.twinUsages");

    /**
     * @param references    the names that use the twin, in a version that they run in
     * @param resolvedByIde whether the IDE resolves any name to the twin, which it then counts as a usage of it
     */
    record Usages(List<PsiJavaCodeReferenceElement> references, boolean resolvedByIde) {
        /**
         * Whether the IDE's own count for the twin may be wrong, and the twin's usages are these: unless no name is
         * resolved to the twin by the IDE or uses it, which the IDE gets right (it is unused).
         */
        boolean replaceTheIdes() {
            return resolvedByIde || !references.isEmpty();
        }
    }

    private TwinUsages() {
    }

    /** Whether {@code element} is a twin (other than a constructor), without looking for its usages. */
    static boolean isTwin(@Nullable PsiElement element) {
        return element instanceof PsiMember member && element instanceof PsiNamedElement
                && !(member instanceof PsiMethod method && method.isConstructor())
                && AnnotationUtil.findAnnotation(member, Guards.MC_IS) != null
                && MultiversionProject.getInstance(member.getProject()).state() != null && Twins.of(member).size() > 1;
    }

    /** The usages of {@code element}, a twin; {@code null} if it is none, or they cannot be found now. */
    static @Nullable Usages of(@Nullable PsiElement element) {
        if (!isTwin(element) || DumbService.isDumb(element.getProject())) {
            return null;
        }
        PsiMember member = (PsiMember) element;
        return CachedValuesManager.getCachedValue(member, USAGES, () -> CachedValueProvider.Result.create(
                Optional.ofNullable(find(member)), PsiModificationTracker.getInstance(member.getProject()),
                MultiversionProject.getInstance(member.getProject()).tracker())).orElse(null);
    }

    private static @Nullable Usages find(PsiMember member) {
        Project project = member.getProject();
        MultiversionProject.State state = MultiversionProject.getInstance(project).state();
        String name = ((PsiNamedElement) member).getName();
        if (state == null || name == null) {
            return null;
        }
        PsiSearchHelper search = PsiSearchHelper.getInstance(project);
        SearchScope scope = search.getUseScope(member).intersectWith(GlobalSearchScope.projectScope(project));
        if (scope instanceof GlobalSearchScope global
                && search.isCheapEnoughToSearch(name, global, null) == PsiSearchHelper.SearchCostResult.TOO_MANY_OCCURRENCES) {
            return null; // then the IDE's own count stays
        }
        Guards guards = new Guards(state.db());
        long versions = guards.of(member);
        List<PsiMember> twins = Twins.of(member);
        // The search may look at several files at once.
        List<PsiJavaCodeReferenceElement> references = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean resolvedByIde = new AtomicBoolean();
        search.processElementsWithWord((element, offset) -> {
            if (element instanceof PsiIdentifier && element.getParent() instanceof PsiJavaCodeReferenceElement reference
                    && reference.getReferenceNameElement() == element) {
                boolean toTwins = false;
                for (ResolveResult result : reference.multiResolve(false)) {
                    toTwins |= twins.contains(result.getElement());
                    if (result.getElement() == member) {
                        resolvedByIde.set(true);
                    }
                }
                if (toTwins && (guards.of(reference) & versions) != 0) {
                    references.add(reference);
                }
            }
            return true;
        }, scope, name, UsageSearchContext.IN_CODE, true);
        return new Usages(List.copyOf(references), resolvedByIde.get());
    }
}

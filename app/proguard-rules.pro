# YukiHook KSP marks the API 102 entry @Keep. Its runtime adapts java_init.list.
# HostMembers resolves DexKit descriptors in the host loader. HookCallback.intercept
# is an API 102 override, and before/after are ordinary virtual calls.

# runner.sh and ProcessBuilder invoke these classes by name through app_process.
-keep,allowoptimization class com.reamicro.fix.cloud.root.Root*Main {
    public static void main(java.lang.String[]);
}

# ExternalSourceLoader loads independently compiled .rmsource files (API 1).
# Keep default arguments, data class copy methods and companion accessors.
-keep interface com.reamicro.fix.association.provider.BookAssociationSearchProvider { public *; }
-keep class com.reamicro.fix.association.provider.BookAssociationSearchProvider$DefaultImpls { public *; }
-keep interface com.reamicro.fix.association.provider.ExternalFeatureProvider { public *; }
-keep interface com.reamicro.fix.association.provider.ReloadableFeatureProvider { public *; }
-keep class com.reamicro.fix.association.provider.ExternalFeatureApi { public *; }
-keep class com.reamicro.fix.association.provider.ExternalHostSymbols { public *; }
-keep class com.reamicro.fix.association.model.BookSource { public *; }
-keep class com.reamicro.fix.association.model.BookSource$Companion { public *; }
-keep class com.reamicro.fix.association.model.BookSearchResult { public *; }
-keep class com.reamicro.fix.settings.ModuleSettingsSnapshot { public *; }
-keep class com.reamicro.fix.settings.SearchSourceGroup { public *; }
-keep class com.reamicro.fix.settings.FontSettingsSnapshot { public *; }
-keep class com.reamicro.fix.settings.RotationSelection { public *; }

# ReloadableFeatureProvider uses this public surface. Kotlin also emits public
# JVM methods for internal generation management and synthetic accessors.
-keep class com.reamicro.fix.reload.ModuleResources {
    public static com.reamicro.fix.reload.ModuleResources INSTANCE;
    public static int $stable;
    public boolean getAccepting();
    public void enable();
    public android.os.Handler handler(android.os.Looper);
    public java.util.concurrent.ExecutorService executor(java.util.concurrent.ExecutorService);
    public java.util.concurrent.ThreadPoolExecutor pool(...);
    public void cleanup(kotlin.jvm.functions.Function0);
    public void blockWhile(kotlin.jvm.functions.Function0);
    public java.lang.AutoCloseable lease(java.lang.String);
    public static java.lang.AutoCloseable lease$default(...);
    public java.lang.Thread thread(...);
    public java.lang.Thread backgroundThread(...);
}

# Kotlin callbacks cross the loader boundary. Kotlin-compiled sources also
# invoke Intrinsics for generated null checks and equality comparisons.
-keep interface kotlin.jvm.functions.Function0 { public *; }
-keep interface kotlin.jvm.functions.Function1 { public *; }
-keep interface kotlin.jvm.functions.Function2 { public *; }
-keep interface kotlin.Function
-keep class kotlin.Unit { public *; }
-keep class kotlin.jvm.internal.DefaultConstructorMarker
-keep,allowoptimization class kotlin.jvm.internal.Intrinsics { public static <methods>; }
-keep class kotlin.jvm.internal.Lambda {
    public <init>(int);
    public int getArity();
}
-keep,allowoptimization class kotlin.jdk7.AutoCloseableKt {
    public static void closeFinally(java.lang.AutoCloseable,java.lang.Throwable);
}

# API 1 sources call these facades for capabilities, search results and settings.
# The factory methods are inherited from the standard library's package parts.
-keep,allowoptimization class kotlin.collections.CollectionsKt
-keep,allowoptimization class kotlin.collections.SetsKt
-keep,allowoptimization class kotlin.collections.MapsKt
-keepclassmembers,allowoptimization class kotlin.collections.CollectionsKt__Collections*Kt {
    public static java.util.List emptyList();
    public static java.util.List listOf(java.lang.Object);
    public static java.util.List listOf(java.lang.Object[]);
    public static java.util.List mutableListOf(java.lang.Object[]);
}
-keepclassmembers,allowoptimization class kotlin.collections.SetsKt__Sets*Kt {
    public static java.util.Set emptySet();
    public static java.util.Set setOf(java.lang.Object);
    public static java.util.Set setOf(java.lang.Object[]);
    public static java.util.Set mutableSetOf(java.lang.Object[]);
}
-keepclassmembers,allowoptimization class kotlin.collections.MapsKt__Maps*Kt {
    public static java.util.Map emptyMap();
    public static java.util.Map mapOf(kotlin.Pair);
    public static java.util.Map mapOf(kotlin.Pair[]);
    public static java.util.Map mutableMapOf(kotlin.Pair[]);
}
-keep,allowoptimization class kotlin.TuplesKt {
    public static kotlin.Pair to(java.lang.Object,java.lang.Object);
}
-keep,allowoptimization class kotlin.Pair { public *; }

# ModuleUiRuntime uses class literals for public types and names for internals.
-keepclassmembers class androidx.compose.ui.platform.AndroidUiDispatcher {
    static kotlin.Lazy Main$delegate;
}
-keep class androidx.compose.ui.platform.GlobalSnapshotManager {
    static java.util.concurrent.atomic.AtomicBoolean started;
}
-keep class androidx.compose.ui.platform.AndroidComposeView {
    static java.lang.Runnable systemPropertiesChangedRunnable;
    static androidx.collection.MutableObjectList composeViews;
}

# Preserve the actual constructor calls and their callers for API 102 hooks.
-keep class androidx.compose.ui.text.font.AsyncTypefaceCache
-keep class androidx.compose.ui.text.font.FontListFontFamilyTypefaceAdapter {
    <init>(...);
    kotlinx.coroutines.CoroutineScope asyncLoadScope;
}
-keep class androidx.compose.ui.text.font.FontFamilyResolverImpl { <init>(...); }
-keep class androidx.compose.foundation.text.selection.SelectedTextType
-keep class androidx.compose.foundation.text.selection.PlatformSelectionBehaviorsImpl {
    <init>(kotlin.coroutines.CoroutineContext,android.content.Context,androidx.compose.foundation.text.selection.SelectedTextType,androidx.compose.ui.text.intl.LocaleList);
}
-keep class androidx.compose.foundation.text.selection.PlatformSelectionBehaviors_androidKt
-keepclassmembers,allowobfuscation class androidx.compose.foundation.text.selection.PlatformSelectionBehaviors_androidKt {
    static androidx.compose.foundation.text.selection.PlatformSelectionBehaviorsImpl *(kotlin.coroutines.CoroutineContext,android.content.Context,androidx.compose.foundation.text.selection.SelectedTextType,androidx.compose.ui.text.intl.LocaleList);
}

# Coroutines also publishes the dispatcher factory in META-INF/services.
-keep,allowobfuscation class kotlinx.coroutines.android.AndroidDispatcherFactory {
    public <init>();
}

# ModuleUiRuntime checks thread-local queues and live workers before retirement.
-keep class kotlinx.coroutines.DefaultExecutor { static java.lang.Thread _thread; }
-keep class kotlinx.coroutines.ThreadLocalEventLoop { static java.lang.ThreadLocal ref; }
-keep class kotlinx.coroutines.EventLoop {
    boolean isActive();
    boolean isUnconfinedQueueEmpty();
}
# moduleRuntimeThread checks the package prefix of coroutine workers.
-keepnames class kotlinx.coroutines.** extends java.lang.Thread

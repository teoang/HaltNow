# kotlinx.serialization ships its own consumer rules. The state file must stay readable across
# versions, so keep the serial names of everything stored (they come from @SerialName anyway).
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

# Reproducible builds (see REPRODUCIBLE_BUILDS.md): R8 doesn't always give this method the same
# parameter type, so two builds of the same code could differ. Left as it is, they don't.
-keepclassmembers,allowshrinking,allowobfuscation class kotlinx.coroutines.flow.FlowKt__LimitKt {
  static java.lang.Object emitAbort$FlowKt__LimitKt(...);
}

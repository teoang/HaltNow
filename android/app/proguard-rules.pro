# kotlinx.serialization ships its own consumer rules. The state file must stay readable across
# versions, so keep the serial names of everything stored (they come from @SerialName anyway).
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

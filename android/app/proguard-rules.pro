# Rules for classes started by name from outside the app go here as they are added.

# The root helper and the device test's probe are started by app_process, which nothing in the
# app's code references.
-keep class io.github.theprismsystem.savehalla.helper.HelperMain {
    public static void main(java.lang.String[]);
}
-keep class io.github.theprismsystem.savehalla.helper.HelperProbe {
    public static void main(java.lang.String[]);
}

# Rules for classes started by name from outside the app go here as they are added.

# The root helper is started by app_process, which nothing in the app's code references.
-keep class io.github.theprismsystem.savehalla.helper.HelperMain {
    public static void main(java.lang.String[]);
}

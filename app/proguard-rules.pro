# R8 rules for release builds (minifyEnabled + shrinkResources, see build.gradle).
#
# Most reflection is covered by the libraries' own consumer rules (Room keeps its generated
# *_Impl classes, lifecycle keeps ViewModel constructors, AndroidX keeps Fragment/Preference
# constructors) and by the rules AAPT2 generates from the manifest, layouts, preference XML and
# the navigation graph (activities, views, fragments named there).

# Fragments are re-created by class name after process death and rotation (FragmentFactory
# instantiates the saved name), and nav_graph.xml / settings.xml name them. Keep each fragment's
# name and public no-arg constructor, so restore works no matter how a fragment was reached.
-keep public class io.github.satyanshs.digitaldiary.** extends androidx.fragment.app.Fragment {
    public <init>();
}

# Navigation safe-args: argument and direction classes are referenced directly from Java, but
# keep their static fromBundle/fromSavedStateHandle in case something looks them up by name.
-keepclassmembers class io.github.satyanshs.digitaldiary.**Args {
    public static ** fromBundle(android.os.Bundle);
}

# UUIDs travel in Bundles (navigation arguments, saved state) as Serializable.
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Remove verbose/debug/info logging from release builds. Warnings and errors stay (they never
# contain diary text; see DiaryRepository.ResultCallback#ignore).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

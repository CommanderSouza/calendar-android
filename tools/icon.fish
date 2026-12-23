#!/usr/bin/env fish
# Fetches Material Symbols Rounded icons as vector drawables: fish tools/icon.fish menu bookmark:fill1
# A name with :plain has no tint of its own, for widgets, which the launcher draws without our theme.
set res (path resolve (status dirname)/../app/src/main/res/drawable)
for spec in $argv
    set parts (string split : $spec)
    set name $parts[1]
    set style default
    set file sym_$name.xml
    set tint 'android:tint="?attr/colorControlNormal" '
    set fill '@android:color/white'
    for flag in $parts[2..-1]
        switch $flag
            case plain
                set file sym_{$name}_plain.xml
                set tint ''
                set fill '#FF000000'
            case 'fill1'
                set style fill1
        end
    end
    set svg (curl -sf https://fonts.gstatic.com/s/i/short-term/release/materialsymbolsrounded/$name/$style/24px.svg)
    or begin; echo "missing: $spec" >&2; continue; end
    set d (string match -rg ' d="([^"]+)"' -- "$svg")
    printf '%s\n' '<vector xmlns:android="http://schemas.android.com/apk/res/android"' \
        "    android:width=\"24dp\" android:height=\"24dp\" $tint""android:viewportWidth=\"960\" android:viewportHeight=\"960\">" \
        '    <group android:translateY="960">' \
        "        <path android:fillColor=\"$fill\" android:pathData=\"$d\"/>" \
        '    </group>' '</vector>' > $res/$file
end

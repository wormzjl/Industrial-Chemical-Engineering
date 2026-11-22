#!/usr/bin/perl
# Lists the classes of src/main that the game cannot reach: walks class names from the mod's entry points
# (@Mod, @EventBusSubscriber, @Mixin), with comments and strings stripped.
# Usage: perl tools/merge-lane/main-reach.pl <repo root> [class to cut]...
# A cut class counts as gone (a simple name cuts every class of that name, a path such as science/integrity/Mechanism
# only that one). Use it on a suspect link: a class that one production line keeps alive shows up only then.
# It works by name, so a reference to a nested type counts, and it does not look at single methods.
# Classes are keyed by their path. A simple name that two classes share resolves, in a file, to the class it imports
# by name, else the one of its own package, else those of the packages it imports with *, else every class of the name.
use strict; use warnings; use File::Find;
my ($R, @cut) = @ARGV;
die "usage: main-reach.pl <repo root> [class to cut]...\n" unless defined $R && -d "$R/src/main/java";
my (%code, %raw, %other, %byname, %simple, %package);
sub strip { my $t = shift; $t =~ s{/\*.*?\*/}{ }gs; $t =~ s{//[^\n]*}{ }g; $t =~ s{"(?:[^"\\\n]|\\.)*"}{""}g; return $t; }
find(sub {
    return unless /\.java$/;
    my $n = $_; $n =~ s/\.java$//;
    (my $q = $File::Find::name) =~ s#.*/src/main/java/##; $q =~ s/\.java$//;
    open(my $i, '<:raw', $_) or die "$_: $!"; local $/; my $t = <$i>; close $i;
    $raw{$q} = $t; $code{$q} = strip($t); $simple{$q} = $n; push @{$byname{$n}}, $q;
    ($package{$q} = $q) =~ s#/[^/]+$##;
}, "$R/src/main/java");
for my $root ("$R/src/test/java", "$R/src/fluidGameTest/java", "$R/src/mcpCompat/java") {
    next unless -d $root;
    find(sub {
        return unless /\.java$/;
        open(my $i, '<:raw', $_) or die "$_: $!"; local $/; $other{$File::Find::name} = strip(<$i>); close $i;
    }, $root);
}
sub resolve {
    my ($q, $n) = @_;
    my @all = @{$byname{$n}};
    return @all if @all == 1;
    my $c = $code{$q};
    my @named = grep { my $d = $_; $d =~ s#/#.#g; $c =~ /\bimport\s+(?:static\s+)?\Q$d\E\s*[;.]/ } @all;
    return @named if @named;
    my @same = grep { $package{$_} eq $package{$q} } @all;
    return @same if @same;
    my @star = grep { my $d = $package{$_}; $d =~ s#/#.#g; $c =~ /\bimport\s+\Q$d\E\.\*\s*;/ } @all;
    return @star if @star;
    return @all;
}
my %refs;
for my $q (keys %code) {
    my %s;
    while ($code{$q} =~ /\b([A-Z][A-Za-z0-9_]+)\b/g) { next unless $byname{$1}; $s{$_} = 1 for grep { $_ ne $q } resolve($q, $1); }
    $refs{$q} = [keys %s];
}
my %x;
for my $c (@cut) { if ($c =~ m#/#) { (my $p = $c) =~ s/\.java$//; $x{$p} = 1; } else { $x{$_} = 1 for @{$byname{$c} // []}; } }
for my $q (keys %refs) { $refs{$q} = [grep { !$x{$_} } @{$refs{$q}}]; }
my @roots = grep { $raw{$_} =~ /\@Mod\b|\@EventBusSubscriber|\@Mixin\b/ && !$x{$_} } keys %raw;
my %seen; my @q = @roots;
while (@q) { my $c = shift @q; next if $seen{$c}++; push @q, @{$refs{$c}}; }
my ($count, $lines) = (0, 0); my @out;
for my $q (sort keys %code) {
    next if $seen{$q};
    my $n = $simple{$q};
    my $l = () = $raw{$q} =~ /\n/g;
    my $t = grep { /\b\Q$n\E\b/ } values %other;
    push @out, sprintf("%-6d test-files=%-3d %s.java", $l, $t, $q);
    $count++; $lines += $l;
}
printf "roots=%d classes=%d reachable=%d unreachable=%d lines=%d\n", scalar(@roots), scalar(keys %code), scalar(keys %seen), $count, $lines;
print "$_\n" for @out;

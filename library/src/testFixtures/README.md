# Where `rules.json` comes from

`resources/rules.json` is the [Apple app's](https://github.com/scooper4711/scrollkeeper) `Tests/RuleCases/rules.json`, byte for byte, as of its commit `e20cb5d60082bb5a53724f0e1afd2b2633df7d34`. That app's rules write it, and both apps are tested against it.

It is copied by hand. Never change it here: a missing case goes into the Apple app's table first. To bring in a newer one, take the whole file, and change the commit above in the same commit:

```sh
git -C <scrollkeeper> show <commit>:Tests/RuleCases/rules.json > library/src/testFixtures/resources/rules.json
```

`PORTED_FROM` is another matter: it names the commit up to which everything was ported, and may be older.

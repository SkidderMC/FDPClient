# FDPClient 
[![State-of-the-art Shitcode](https://img.shields.io/static/v1?label=State-of-the-art&message=Shitcode&color=7B5804)](https://github.com/trekhleb/state-of-the-art-shitcode)
![GitHub code size in bytes](https://img.shields.io/github/languages/code-size/SkidderMC/FDPClient)
![GitHub lines of code](https://tokei.rs/b1/github/SkidderMC/FDPClient)
![Minecraft](https://img.shields.io/badge/game-Minecraft-brightgreen)  
A free mixin-based injection hacked-client for Minecraft using Minecraft Forge.

Website: [fdpinfo.github.io](https://fdpinfo.github.io)  
Latest [github-actions](https://github.com/SkidderMC/FDPClient/actions/workflows/build.yml?query=event%3Apush)  
Discord: [dsc.gg/fdpdiscord](https://dsc.gg/fdpdiscord)

# Contributing to FDPClient

Contributions are welcome. To get your pull request merged, please follow the rules below.

Questions? Ask on [Discord](https://discord.gg/WV6qPzyqTx). Found a bug or have an idea? [Open an issue](https://github.com/SkidderMC/FDPClient/issues).

## Getting started

1. Fork the repository and set up your environment with the [workspace guide](docs/WORKSPACE.md).
2. Create a branch for your change.
3. Make the change and test it in game.
4. Run the same checks as our CI:

   ```sh
   ./gradlew check build
   ```

   On Windows, use `gradlew.bat check build`.
5. [Open a pull request](https://github.com/SkidderMC/FDPClient/compare) against `main`.

For large features, open an issue first so we can agree on the idea before you spend time on it.

## Requirements

- **It must build and pass every check.** This includes the tests and [Detekt](https://github.com/detekt/detekt).
- **Do not add entries to `config/detekt/baseline.xml`.** The baseline only covers old code. Fix new violations instead of hiding them.
- **Write new code in Kotlin** where possible. Mixins are the exception: keep them in Java.
- **One feature or function per pull request.** If you have more than one, open a separate pull request for each. Do not mix in unrelated fixes or reformatting.
- **Test everything.** Every change must be tested before you open the pull request, even small ones. Anything that affects the client must be tested in game. Untested code will not be merged.
- **Explain what changed, why, and how you tested it.** For bypasses, include the server or anticheat you tested on.
- **Every new Kotlin and Java file must start with the [FDPClient header](#file-header).**
- **Do not break user configs.** Do not rename or remove modules or settings without migrating existing configs.
- **Stay compatible.** Code must run on Java 8 and Minecraft 1.8.9. Ask before adding a new dependency.
- **AI-assisted code is allowed, but you are responsible for it.** You must understand it, test it and be able to explain it. We will close pull requests that were clearly generated and never tested.

## File header

Put this at the top of every new `.kt` and `.java` file, including tests, before the `package` line:

```kotlin
/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
```

## Code style

Use Kotlin features when they make the code shorter and easier to read.

Do:

```kotlin
Timer().schedule(2000L) {
    // your code
}
```

Don't:

```kotlin
Timer().schedule(object : TimerTask() {
    override fun run() {
        // your code
    }
}, 2000L)
```

### Mixins

FDPClient uses Mixins to modify Minecraft classes at runtime, so we do not have to ship Mojang's copyrighted code. If you are new to them, read the [Mixin documentation](https://docs.spongepowered.org/5.1.0/en/plugin/internals/mixins.html).

## Commit messages

Use `type(scope): description`. The scope is optional.

```text
feat(hud): add performance history to Legacy and Modern
fix(rotation): preserve server yaw on release
docs: update the workspace guide
```

Common types are `feat`, `fix`, `docs`, `test` and `refactor`.

## Skidding

Write original code whenever you can, and do not directly steal code. Studying how a closed-source client behaves, for example with a packet logger, and writing your own implementation is welcome.

If you reuse open-source code, credit the source in your pull request and make sure its license is compatible with ours.

## Useless features

We do not accept features that only you would use, or that can already be achieved by changing a value, binding a key or using the macro system.

For example, a "Timer" option in InfiniteAura is unnecessary: you can bind Timer to the same key as InfiniteAura, or use a macro.

## License

FDPClient is licensed under the [GNU General Public License v3.0](LICENSE). By contributing, you agree that your contribution is released under the same license.

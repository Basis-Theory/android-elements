### [2.9.1](https://github.com/Basis-Theory/android-elements/compare/2.9.0...2.9.1) (2026-12-17)


### Bug Fixes

* let a scan start from the camera permission callback ([#45](https://github.com/Basis-Theory/android-elements/issues/45)) ([0254cee](https://github.com/Basis-Theory/android-elements/commit/0254ceee5103f33db6cf4cc11a8e47b03b888238))


## [2.9.0](https://github.com/Basis-Theory/android-elements/compare/2.8.2...2.9.0) (2026-12-17)


### Features

* **ENG-9922:** card scanning ([#43](https://github.com/Basis-Theory/android-elements/issues/43)) ([1912717](https://github.com/Basis-Theory/android-elements/commit/191271738c98e0ecf84d7f70d4ecdb75df196483))


### [2.8.2](https://github.com/Basis-Theory/android-elements/compare/2.8.1...2.8.2) (2026-09-18)


### Bug Fixes

* **ENG-11715:** resolve one regional url for every client including proxy ([#40](https://github.com/Basis-Theory/android-elements/issues/40)) ([203c5f1](https://github.com/Basis-Theory/android-elements/commit/203c5f1932083d57dbbe5dcd129930eff2866eaa))


### Continuous Integration

* retry the acceptance run when the emulator fails to boot ([#41](https://github.com/Basis-Theory/android-elements/issues/41)) ([cd03cc2](https://github.com/Basis-Theory/android-elements/commit/cd03cc2d1a4bad99da20ef9c6b31368cbd6973ce))


### [2.8.1](https://github.com/Basis-Theory/android-elements/compare/2.8.0...2.8.1) (2026-07-13)


### Bug Fixes

* **ENG-11542:** use bt_semantic_release app token for release write-back ([#38](https://github.com/Basis-Theory/android-elements/issues/38)) ([187e675](https://github.com/Basis-Theory/android-elements/commit/187e675e8531c48bd88334f2bb74d9920af7bc3c))


## [2.8.0](https://github.com/Basis-Theory/android-elements/compare/2.7.1...2.8.0) (2026-03-12)


### Features

* adding android Environment type ([#35](https://github.com/Basis-Theory/android-elements/issues/35)) ([2cb888b](https://github.com/Basis-Theory/android-elements/commit/2cb888bc15b48707df27ffd3aeb033c5ab6ad43e))


### [2.7.1](https://github.com/Basis-Theory/android-elements/compare/2.7.0...2.7.1) (2026-03-11)


### Bug Fixes

* fixing session nonce and key values ([#34](https://github.com/Basis-Theory/android-elements/issues/34)) ([b2897d0](https://github.com/Basis-Theory/android-elements/commit/b2897d038271b71828be47098fc8269845810c3d))


## [2.7.0](https://github.com/Basis-Theory/android-elements/compare/2.6.0...2.7.0) (2026-02-13)


### Features

* implement token update ([#33](https://github.com/Basis-Theory/android-elements/issues/33)) ([4629934](https://github.com/Basis-Theory/android-elements/commit/462993458b0bec10d102d895226c4dbaded7da1d))


## [2.6.0](https://github.com/Basis-Theory/android-elements/compare/2.5.0...2.6.0) (2026-02-04)


### Features

* add new CopyEvent and listeners when copying to clipboard ([#32](https://github.com/Basis-Theory/android-elements/issues/32)) ([1efcb72](https://github.com/Basis-Theory/android-elements/commit/1efcb72a5301f0d1c87521bc83a15bb73502934e))


## [2.5.0](https://github.com/Basis-Theory/android-elements/compare/2.4.0...2.5.0) (2025-12-11)


### Features

* add environment option ([#27](https://github.com/Basis-Theory/android-elements/issues/27)) ([88cb091](https://github.com/Basis-Theory/android-elements/commit/88cb09126e56d40fbeb325c9660f742ce0bc901a))


## [2.4.0](https://github.com/Basis-Theory/android-elements/compare/2.3.0...2.4.0) (2025-12-10)


### Features

* filter bin info based on user input ([#31](https://github.com/Basis-Theory/android-elements/issues/31)) ([17d98a9](https://github.com/Basis-Theory/android-elements/commit/17d98a9c2bcff6dfd077c407595b6d3685923997))


## [2.3.0](https://github.com/Basis-Theory/android-elements/compare/2.2.0...2.3.0) (2025-11-26)


### ⚠ BREAKING CHANGES

* Add ability to do BIN lookups for cards for Android. (#25)

### Features

* Add ability to do BIN lookups for cards for Android. ([#25](https://github.com/Basis-Theory/android-elements/issues/25)) ([cbc2fe7](https://github.com/Basis-Theory/android-elements/commit/cbc2fe745896f847ed1a6acbbe49f80f31872990))
* Add cobadge support to android elements ([#26](https://github.com/Basis-Theory/android-elements/issues/26)) ([3fc5f25](https://github.com/Basis-Theory/android-elements/commit/3fc5f255b6082c6db08ac4f2f92574cea651aa62))


## [2.2.0](https://github.com/Basis-Theory/android-elements/compare/2.1.0...2.2.0) (2025-11-13)


### Features

* expose device info on requests ([#24](https://github.com/Basis-Theory/android-elements/issues/24)) ([97ca697](https://github.com/Basis-Theory/android-elements/commit/97ca6971ff6ac13cc67a35564a80690d84825f40))


## [2.1.0](https://github.com/Basis-Theory/android-elements/compare/2.0.0...2.1.0) (2025-10-30)


### Features

* adds token intents ([#23](https://github.com/Basis-Theory/android-elements/issues/23)) ([e83f20f](https://github.com/Basis-Theory/android-elements/commit/e83f20f01a7cfbdceefc97c37806e5ccf52b6195))


## [2.0.0](https://github.com/Basis-Theory/android-elements/compare/1.2.0...2.0.0) (2025-10-29)


### ⚠ BREAKING CHANGES

* api key is now required to init the library

* fix: complete migration from basistheory-java to java-sdk

- Fix ProxyApi response parsing to handle raw JSON responses correctly
- Fix Token.toAndroid() conversion to handle Optional fields properly
- Remove unused imports and functions
- All tests now passing

* ci: fix security workflows

* ci: add public security workflows

* fix: remove dev key

### Features

* migrate from bt java to java-sdk ([#19](https://github.com/Basis-Theory/android-elements/issues/19)) ([49ccf22](https://github.com/Basis-Theory/android-elements/commit/49ccf22802b40f4bfbec14679321c75da3088f6e))


## [1.2.0](https://github.com/Basis-Theory/android-elements/compare/1.1.0...1.2.0) (2025-07-04)


### Features

* including token alias in the return when encrypting multiple tokens ([6015b85](https://github.com/Basis-Theory/android-elements/commit/6015b85483c7db58c4fec3e60f46e07eecb30dc3))


## [1.1.0](https://github.com/Basis-Theory/android-elements/compare/1.0.0...1.1.0) (2025-06-19)


### Features

* JWE Encryption Support ([#21](https://github.com/Basis-Theory/android-elements/issues/21)) ([e930d30](https://github.com/Basis-Theory/android-elements/commit/e930d30ad2c375b362f2a643bedc9e95a0610da4))


## [1.0.0](https://github.com/Basis-Theory/android-elements/compare/0.0.1...1.0.0) (2025-01-14)


### ⚠ BREAKING CHANGES

* releases stable 1.0.0 version to replace deprecated basistheory-android package

### chore

* Updates Dependencies and Migrates to Gradle Kotlin DSL ([#8](https://github.com/Basis-Theory/android-elements/issues/8)) ([1b99f51](https://github.com/Basis-Theory/android-elements/commit/1b99f5173d9fa45ae97250f94f36bf8ec4d1d893))



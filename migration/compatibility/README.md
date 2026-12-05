# OCL Compatibility Layer

The universal Core must not depend on Fabric, Forge,
NeoForge, Quilt or Minecraft implementation classes.

Loader adapters provide bootstrap and event integration.

Version adapters isolate Minecraft API changes.

Do not remove an existing Mixin until its replacement
has passed functional tests on every supported target.

The common API scaffolding is not a complete loader
implementation. It must be connected to real adapters.

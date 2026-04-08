# Speed Build Challenge

A Minecraft Fabric mod that adds timed building challenges with ghost outlines and scoring.

## Features

- `/speedbuild` command to start a building challenge
- Ghost outline made of glass blocks shows the target structure
- 5 different structures: Small House, Tower, Bridge, Pyramid, and Arch
- 60-second timer with countdown warnings at 30s, 10s, and final 5 seconds
- Visual feedback: green particles for correct blocks, red flames for wrong blocks
- Score calculated as percentage of blocks correctly placed
- Automatic cleanup when challenge ends

## How to Play

1. Run `/speedbuild` to start a challenge
2. A random structure will appear as a glass outline near you
3. Build the structure using the correct blocks (matching what the template requires)
4. Get feedback as you build - green particles mean correct, red flames mean wrong
5. Complete as much as you can before the 60-second timer ends
6. See your final score when time runs out!

## Structure Templates

- **Small House**: Oak planks floor and roof with oak log corners (5x5x5)
- **Tower**: Cobblestone pillars with stone brick top (3x3x7)
- **Bridge**: Oak planks deck with fence posts at ends (7x3 span)
- **Pyramid**: Sandstone 3-tier pyramid (5x5 base)
- **Arch**: Stone brick arch gateway (5 blocks tall)

## Requirements

- Minecraft 1.21.1
- Fabric Loader 0.16+
- Fabric API

## Installation

1. Install Fabric for Minecraft 1.21.1
2. Download the JAR from `build/libs/`
3. Place it in your `.minecraft/mods/` folder

## Building

```
gradle build
```

The compiled JAR will be in `build/libs/`.

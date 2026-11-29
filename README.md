# Little Civilization — Minecraft Forge 1.20.1

An offline NPC settlement mod. No external AI API or paid key is required.

## Current foundation
- Resident spawn egg in the Spawn Eggs creative tab.
- Each new resident receives a random name, profession and personality.
- Residents save their name, needs, mood, partner and current order in the world.
- Basic day/night routine: residents seek nearby beds and enter a sleeping pose at night, then resume normal behavior by day.
- Residents seek social interaction, can form pairs and may create children under limited conditions.
- Uses Minecraft's built-in navigation and mob AI.

## Important: early foundation, not a finished simulator
The management menu, global resident list, complete profession work cycles, mining/farming, structure blueprints and full relationship system still need implementation and testing. They are not claimed as complete in this build.

## Build
Requires Java 17, Minecraft 1.20.1 and Forge 47.4.9. GitHub Actions builds the JAR on pushes to the `little-civilization` branch.

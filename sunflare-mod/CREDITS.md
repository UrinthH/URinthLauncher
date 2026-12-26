# Credits

The sky look of this mod (Sky Colors, Sun Angle, Soft Fog, Realistic Clouds) follows the
**MakeUp - Ultra Fast** shader pack by **javiergcim**.

- Modrinth: https://modrinth.com/shader/makeup-ultra-fast-shaders
- Source: https://github.com/javiergcim/MakeUpUltraFast

The pack's author asks for a credit and the official URLs when its work is used; this is that credit.

## What is from the pack

- **The look and the numbers behind it:** the tilt of the sun's path, the colours of the sky, the horizon and the clouds (and how they
  change with the time of day, sunsets, night and rain), the soft roll-off of bright colours, the heights of the cloud layer (319, 375
  and 590 blocks), how thick a cloud grows (56 blocks down and 215 up from the middle, so flat undersides and tall tops), how much
  cloud is needed to be solid, the shine of thin clouds near the sun, and how fast the clouds drift (6 blocks a second).
- **One data file, the cloud noise picture.** `src/main/resources/assets/urinth_sunflare/cloudnoise.bin` is the pack's
  `clouds_natural_512_R_8bit.png` (512 x 512 values of 8 bits) with the values unchanged; only the file format is different (raw
  bytes instead of PNG, so the mod can read it without an image library). It is what gives the clouds the pack's shapes.
  The pack is licensed under the **GNU Lesser General Public License v3.0**, so that file is too. Next to it are
  `cloudnoise-NOTICE.txt` (the credit, the URLs and the SHA-256 of the file) and `LICENSE-MakeUpUltraFast-LGPL-3.0.txt` (the pack's
  licence text). A unit test checks that the file is the one the notice describes. To use another noise, replace the file with one
  of the same format or delete it: the mod then makes up a noise of its own (`CloudField.field`), with a different cloud pattern.

## What is not from the pack

No shader code is in this mod. The pack draws its clouds on the graphics card, for every pixel of the screen. This mod has no
shader: a background thread on the processor looks along the line of sight through the same cloud layer for every point of a picture
of the whole sky (the pack's noise, its cut levels, its heights, its colour recipe), the picture is given to the game as one texture
and drawn once on a dome, and between two pictures it is slid a little every frame to follow the wind and the player's steps. This is
a new implementation in Java, and it is an approximation of the pack, not a copy of it: the picture is much smaller than the screen,
so the clouds are somewhat softer than the pack's; there is no dithering, bloom or sharpening; and the clouds keep their shape and
drift with the wind, as in the pack's High profile (the pack's separate "dynamic clouds" mode, where the shapes change, is not
included).

## Licence

The code of this mod is MIT licensed. The cloud noise file described above is data of the pack and stays under the pack's
LGPL-3.0 licence.

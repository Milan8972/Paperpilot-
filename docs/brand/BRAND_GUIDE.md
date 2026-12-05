# PaperPilot Official Brand Kit & Design Guidelines

**Product Name:** PaperPilot  
**Tagline:** *One Workspace. Every PDF Tool.*

## 1. Logo System & Deliverable Assets

All PaperPilot brand marks combine a **folded document sheet**, the letter **P**, and a **clean paper plane swoosh** signifying speed, precision, and control.

| # | Variation | File / Location |
|---|---|---|
| 1 | Primary Horizontal Logo (SVG) | `docs/brand/paperpilot_logo_horizontal.svg` |
| 2 | Standalone Square App Icon (SVG) | `docs/brand/paperpilot_icon.svg` |
| 3 | Monochrome Dark Logo (SVG) | `docs/brand/paperpilot_logo_monochrome.svg` |
| 4 | White Reverse Logo for Dark Surfaces (SVG) | `docs/brand/paperpilot_logo_white.svg` |
| 5 | Android Adaptive Launcher Icon | `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` + `ic_launcher_round.xml` |
| 6 | Android Legacy Density Icons (MDPI–XXXHDPI) | `app/src/main/res/mipmap-*/ic_launcher*.webp` |
| 7 | Android In-App High-Res Official Icon | `app/src/main/res/drawable/ic_paperpilot_official.png` |
| 8 | Android Splash Screen & Brand Header | `SplashAndOnboardingScreen.kt` & `HomeDashboardScreen.kt` |
| 9 | Windows Desktop App Brand Mark | `windows/PaperPilot.Windows/Views/MainWindow.xaml` |
| 10 | Small Favicon / Toolbar Monogram | Scalable from `docs/brand/paperpilot_icon.svg` at 16px, 24px, 32px, 48px |

## 2. Official Color Palette

| Role | Hex | Usage |
|---|---|---|
| **Primary Indigo** | `#5146C7` | Primary buttons, active navigation, brand monogram |
| **Accent Violet** | `#7467E8` | Gradients, AI highlights, secondary interactive accents |
| **Deep Navy** | `#17113F` | Primary headlines, monochrome dark logo, splash gradient top |
| **Pure White** | `#FFFFFF` | Cards, surfaces, PDF canvas framing, reverse logo |
| **Light Surface** | `#F4F5F9` | Light theme app canvas & sidebars |
| **Dark Surface** | `#151923` | Dark theme app canvas & reading surround |
| **Emerald Success** | `#18A58C` | Verified redaction, local storage status, success outcomes |
| **Amber Notice** | `#E6A23C` | Offline mode banner, warnings, star highlights |
| **Crimson PDF / Danger** | `#DC4C5B` | PDF document badges, destructive confirmation actions |

## 3. Typography

- **Android:** Material 3 Typography scale (`Roboto` / system sans-serif), generous 8dp grid spacing, 48dp minimum interactive targets.
- **Windows:** `Segoe UI Variable` / `Segoe UI` with `Inter` fallback for crisp desktop document density.
- **Wordmark Styling:** Bold geometric sans-serif (`800` weight), tight `-2%` tracking, `"Paper"` in `#17113F` and `"Pilot"` in `#5146C7`.

## 4. Logo Spacing & Clear-Space Rules

- Maintain a minimum clear space equal to **25% of the icon width** on all four sides of the standalone icon or horizontal lockup.
- Never stretch, skew, rotate, add unapproved drop shadows, or place the dark logo directly on `#151923` dark surfaces (use `paperpilot_logo_white.svg` instead).
- Minimum render size: **24dp** on mobile toolbars, **16px** for Windows taskbar/favicon, **48dp+** for splash and onboarding heroes.

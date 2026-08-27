import fs from "node:fs/promises";
import path from "node:path";

const root = path.resolve(import.meta.dirname, "..");
const outputPath = path.join(root, "playstore", "listings.json");
const localeDir = path.join(root, "playstore", "localizations");

const locales = [
  "af", "sq", "am", "ar", "hy-AM", "az-AZ", "bn-BD", "eu-ES", "be", "bg",
  "my-MM", "ca", "zh-HK", "zh-CN", "zh-TW", "hr", "cs-CZ", "da-DK", "nl-NL",
  "en-AU", "en-CA", "en-US", "en-GB", "en-IN", "en-SG", "en-ZA", "et", "fil",
  "fi-FI", "fr-CA", "fr-FR", "gl-ES", "ka-GE", "de-DE", "el-GR", "gu", "iw-IL",
  "hi-IN", "hu-HU", "is-IS", "id", "it-IT", "ja-JP", "kn-IN", "kk", "km-KH",
  "ko-KR", "ky-KG", "lo-LA", "lv", "lt", "mk-MK", "ms-MY", "ms", "ml-IN",
  "mr-IN", "mn-MN", "ne-NP", "no-NO", "fa", "fa-AE", "fa-AF", "fa-IR", "pl-PL",
  "pt-BR", "pt-PT", "pa", "ro", "rm", "ru-RU", "sr", "si-LK", "sk", "sl",
  "es-419", "es-ES", "es-US", "sw", "sv-SE", "ta-IN", "te-IN", "th", "tr-TR",
  "uk", "ur", "vi",
];

const english = {
  title: "openVideo: Video Editor",
  shortDescription: "Track subjects, zoom smoothly, and edit videos privately.",
  fullDescription: `Your subject moves. OVAPP9347 keeps it in frame.

OVAPP9347 is a private, open-source video editor for Android. Tap a person, vehicle, animal, or other subject. The app calculates follow and zoom curves directly on your device and helps keep the subject in focus throughout the clip.

AUTOMATIC SUBJECT FOLLOW
Select your subject with one tap. OVAPP9347 analyzes its movement locally and creates follow points for smoother framing.

SMOOTH ZOOM AND SPEED CURVES
Create fluid transitions instead of abrupt jumps. Control zoom and playback speed along the timeline without a complicated keyframe interface.

TOOLS FOR MOBILE CREATORS
• Trim and crop videos
• Choose formats for Reels, Shorts, and standard videos
• Apply filters and adjust their intensity
• Fine-tune playback speed
• Export individual video frames
• Save videos with your own file name
• Save projects and reopen them later

LOCAL AND PRIVATE
Your videos stay on your device. OVAPP9347 requires no account and no Internet permission. There are no ads, analytics SDKs, or cloud uploads.

OPEN SOURCE
The source code is public under the Apache 2.0 license. Bug reports, ideas, and community contributions are welcome.

Tap your subject. Shape the movement. Export your clip.`,
  releaseNotes: "First test release with local subject follow, smooth zoom and speed curves, saved projects, video export, and frame export.",
};

const german = {
  title: "openVideo: Video Editor",
  shortDescription: "Objekte verfolgen, sanft zoomen und Videos lokal bearbeiten – ohne Cloud.",
  fullDescription: `Dein Motiv bewegt sich. openVideo hält es im Bild.

openVideo ist ein privater Open-Source-Videoeditor für Android. Tippe eine Person, ein Fahrzeug, ein Tier oder ein anderes Motiv an. Die App berechnet Follow- und Zoom-Kurven direkt auf deinem Gerät und hilft dir, das Motiv während des Clips im Fokus zu halten.

MOTIVE AUTOMATISCH VERFOLGEN
Wähle dein Motiv mit einem Fingertipp aus. openVideo analysiert seine Bewegung lokal und erstellt passende Follow-Punkte für ein ruhigeres, gezieltes Framing.

SANFTE ZOOM- UND SPEED-KURVEN
Erzeuge flüssige Übergänge statt harter Sprünge. Steuere Zoom und Wiedergabegeschwindigkeit entlang der Timeline – ohne komplizierte Keyframe-Ansichten.

WERKZEUGE FÜR MOBILE CREATOR
• Videos trimmen und zuschneiden
• Formate für Reels, Shorts und klassische Videos wählen
• Filter anwenden und ihre Intensität anpassen
• Wiedergabegeschwindigkeit präzise steuern
• Einzelbilder aus dem Video exportieren
• Videos unter einem eigenen Dateinamen speichern
• Projekte sichern und später wieder öffnen

LOKAL UND PRIVAT
Deine Videos bleiben auf deinem Gerät. openVideo benötigt kein Konto und keine Internetberechtigung. Es gibt keine Werbung, keine Analyse-SDKs und keinen Cloud-Upload.

OPEN SOURCE
Der Quellcode ist öffentlich und unter der Apache-2.0-Lizenz verfügbar. Fehlerberichte, Ideen und Beiträge aus der Community sind willkommen.

Ideal für Sport-, Reise-, Fahrzeug-, Tier-, Produkt- und Social-Media-Clips, bei denen ein bewegtes Motiv zuverlässig im Mittelpunkt bleiben soll.

Tippe dein Motiv an. Gestalte die Bewegung. Exportiere deinen Clip.`,
  releaseNotes: "Erste Testversion mit lokalem Objekt-Follow, sanften Zoom- und Speed-Kurven, speicherbaren Projekten sowie Video- und Einzelbildexport.",
};

const romansh = {
  title: "openVideo: Video Editor",
  shortDescription: "Suonda subjects, zooma suav e modifitgescha videos en moda privata.",
  fullDescription: `Tes subject sa mova. openVideo al tegna en il maletg.

openVideo è in editur da video privat ed open source per Android. Tippe sin ina persuna, in vehichel, in animal u in auter subject. L'app calculescha localmain curvas da suandar e da zoom directamain sin tes apparat e gida a tegnair il subject en il focus durant il clip.

SUANDAR AUTOMATICAMAIN IL SUBJECT
Tscherna tes subject cun in tip. openVideo analisescha localmain sia movimentaziun e creescha puncts da suandar per in framing pli calm.

CURVAS DA ZOOM E SVELTEZZA SUAVAS
Cree transiziuns fluidas empè da sigls andetgs. Controllescha il zoom e la sveltezza da reproducziun sin la lingia dal temp senza ina interfatscha da keyframes cumplitgada.

UTENSILS PER CREATURS MOBILS
• Tagliar e recurtar videos
• Tscherner formats per Reels, Shorts e videos standards
• Applitgar filters ed adattar lur intensitad
• Adattar precisamain la sveltezza
• Exportar singuls maletgs dal video
• Memorisar videos cun in agen num da datoteca
• Memorisar projects ed als avrir pli tard

LOCAL E PRIVAT
Tes videos restan sin tes apparat. openVideo na dovra nagin conto e nagina permissiun d'internet. I na dat nagina reclama, nagins SDKs d'analisa e nagins uploads en la cloud.

OPEN SOURCE
Il code funtauna è public sut la licenza Apache 2.0. Rapports d'errors, ideas e contribuziuns da la communitad èn bainvegnids.

Tippe sin tes subject. Furma il moviment. Exportescha tes clip.`,
  releaseNotes: "Emprima versiun da test cun suandar localmain subjects, curvas da zoom e sveltezza, projects memorisads ed export da videos e maletgs.",
};

const targetOverrides = {
  "zh-HK": "zh-TW",
  "zh-CN": "zh-CN",
  "zh-TW": "zh-TW",
  fil: "tl",
  "iw-IL": "he",
};

function translationTarget(locale) {
  if (targetOverrides[locale]) return targetOverrides[locale];
  return locale.split("-")[0];
}

function restoreBrand(value) {
  return value
    .replaceAll("OVAPP9347", "openVideo")
    .replaceAll("OVAPP 9347", "openVideo")
    .replaceAll("OPENVIDEO", "openVideo")
    .replaceAll("Openvideo", "openVideo");
}

async function translate(text, target, attempt = 1) {
  const endpoint = new URL("https://translate.googleapis.com/translate_a/single");
  endpoint.searchParams.set("client", "gtx");
  endpoint.searchParams.set("sl", "en");
  endpoint.searchParams.set("tl", target);
  endpoint.searchParams.set("dt", "t");
  const response = await fetch(endpoint, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded;charset=UTF-8" },
    body: new URLSearchParams({ q: text }),
  });
  if (!response.ok) {
    if (attempt < 4) {
      await new Promise((resolve) => setTimeout(resolve, attempt * 750));
      return translate(text, target, attempt + 1);
    }
    throw new Error(`Translation failed for ${target}: HTTP ${response.status}`);
  }
  const body = await response.json();
  return restoreBrand(body[0].map((part) => part[0]).join(""));
}

async function createListing(locale) {
  if (locale === "de-DE") return { ...german, translationStatus: "reviewed-source" };
  if (locale === "rm") return { ...romansh, translationStatus: "manual-draft-needs-native-review" };
  if (locale.startsWith("en-")) {
    return {
      ...english,
      fullDescription: restoreBrand(english.fullDescription),
      translationStatus: locale === "en-US" ? "reviewed-source" : "regional-source-copy",
    };
  }

  const target = translationTarget(locale);
  const [shortDescription, fullDescription, releaseNotes] = await Promise.all([
    translate(english.shortDescription, target),
    translate(english.fullDescription, target),
    translate(english.releaseNotes, target),
  ]);
  let safeShortDescription = shortDescription;
  if ([...safeShortDescription].length > 80) {
    safeShortDescription = await translate("Track subjects and edit videos privately.", target);
  }
  if ([...safeShortDescription].length > 80) {
    throw new Error(`${locale}: short description remains above 80 characters`);
  }
  return {
    title: english.title,
    shortDescription: safeShortDescription,
    fullDescription,
    releaseNotes,
    translationStatus: "machine-draft-needs-native-review",
  };
}

await fs.mkdir(localeDir, { recursive: true });
const listings = {};
const queue = [...locales];
const workers = Array.from({ length: 4 }, async () => {
  while (queue.length > 0) {
    const locale = queue.shift();
    const listing = await createListing(locale);
    listings[locale] = listing;
    process.stdout.write(`${locale} `);
  }
});
await Promise.all(workers);

const orderedListings = Object.fromEntries(locales.map((locale) => [locale, listings[locale]]));
const output = {
  schemaVersion: 1,
  packageName: "com.openvideo.app",
  defaultLocale: "en-US",
  generatedAt: new Date().toISOString(),
  translationNotice: "Machine-generated translations require native-speaker review before public production rollout.",
  assets: {
    icon: "playstore/icon-final.png",
    featureGraphic: "playstore/feature-graphic-international.png",
    phoneScreenshots: [
      "playstore/screenshots/phone-en/01-subject-follow.png",
      "playstore/screenshots/phone-en/02-smooth-curves.png",
      "playstore/screenshots/phone-en/03-creator-tools.png",
      "playstore/screenshots/phone-en/04-private-export.png",
    ],
    localized: {
      "de-DE": {
        featureGraphic: "playstore/feature-graphic-v5.png",
        phoneScreenshots: [
          "playstore/screenshots/phone-de-v2/01-object-follow.png",
          "playstore/screenshots/phone-de-v2/02-smooth-curves.png",
          "playstore/screenshots/phone-de-v2/03-creator-tools.png",
          "playstore/screenshots/phone-de-v2/04-local-export.png",
        ],
      },
    },
  },
  listings: orderedListings,
};

await fs.writeFile(outputPath, `${JSON.stringify(output, null, 2)}\n`, "utf8");
await Promise.all(locales.map(async (locale) => {
  const localePath = path.join(localeDir, `${locale}.json`);
  await fs.writeFile(localePath, `${JSON.stringify({ locale, ...orderedListings[locale] }, null, 2)}\n`, "utf8");
}));
process.stdout.write(`\nWrote ${locales.length} localizations to ${outputPath}\n`);

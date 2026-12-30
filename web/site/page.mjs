// Opens the application, and says why when it cannot.
const isFrench = navigator.language.startsWith("fr");
const wait = document.getElementById("wait");
document.documentElement.lang = isFrench ? "fr" : "en";
wait.textContent = isFrench ? "J’ouvre Florilège…" : "Opening Florilège…";
try {
    // Inside another page, what is typed or touched here could be led astray. The small server forbids it by itself.
    if (self !== top) throw new Error("Inside another page");
    await import("./florilege-web-ui.mjs");
    wait.textContent = "";
} catch (error) {
    console.error(error);
    wait.textContent = isFrench
        ? "Florilège n’a pas pu s’ouvrir. Il faut un navigateur récent : sur un iPhone, iOS 18.2 ou plus."
        : "Florilège could not open. It needs a recent browser: on an iPhone, iOS 18.2 or later.";
}

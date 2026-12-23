import { enableOfflinePractice } from "./web-install.js";
import { startLesson } from "./lesson.js";
import { initializeTranslations } from "./translations.js";

initializeTranslations();
startLesson();
enableOfflinePractice();

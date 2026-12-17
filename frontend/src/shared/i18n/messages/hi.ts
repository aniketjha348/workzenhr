// Hindi catalogue (issue #43/#48). Intentionally PARTIAL: any key missing
// here falls back to the English source, so translations can ship
// incrementally without ever rendering a blank or a key.
//
// Terminology notes for translators:
// - statutory terms (PF, ESI, TDS, payslip) stay in their familiar form;
// - "workspace" is rendered as "वर्कस्पेस", tenant as "संस्थान" when needed.

import type { MessageKey } from "./en";

export const hi: Partial<Record<MessageKey, string>> = {
  // -- shared ------------------------------------------------------------
  "common.tryAgain": "फिर से कोशिश करें",
  "common.cancel": "रद्द करें",
  "common.save": "सहेजें",
  "common.loading": "लोड हो रहा है…",

  // -- authentication ----------------------------------------------------
  "auth.login.title": "अपने वर्कस्पेस में साइन इन करें",
  "auth.login.description": "जारी रखने के लिए अपनी जानकारी दर्ज करें।",
  "auth.login.workEmail": "कार्य ईमेल",
  "auth.login.password": "पासवर्ड",
  "auth.login.signIn": "साइन इन",
  "auth.login.verifyAndSignIn": "सत्यापित करें और साइन इन करें",
  "auth.login.forgotPassword": "पासवर्ड भूल गए?",
  "auth.login.totpLabel": "ऑथेंटिकेटर कोड",
  "auth.login.totpHelp": "साइन इन पूरा करने के लिए अपने ऑथेंटिकेटर ऐप से वर्तमान कोड दर्ज करें।",
  "auth.login.welcomeBack": "वापसी पर स्वागत है",
  "auth.login.failedTitle": "साइन इन नहीं हो सका",
  "auth.login.sessionExpiredTitle": "सत्र समाप्त हो गया",
  "auth.login.sessionExpiredBody": "आपका सत्र समाप्त हो गया। जारी रखने के लिए फिर से साइन इन करें।",
  "auth.login.emailInvalid": "मान्य ईमेल पता दर्ज करें।",
  "auth.login.passwordRequired": "अपना पासवर्ड दर्ज करें।",
  "auth.login.genericError": "कुछ गलत हो गया। कृपया फिर से कोशिश करें।",

  // -- password reset ----------------------------------------------------
  "auth.reset.requestTitle": "अपना पासवर्ड रीसेट करें",
  "auth.reset.requestDescription": "अपने खाते से जुड़ा ईमेल दर्ज करें और हम आपको रीसेट लिंक भेजेंगे।",
  "auth.reset.sendLink": "रीसेट लिंक भेजें",
  "auth.reset.checkEmail": "अपना ईमेल देखें",
  "auth.reset.checkEmailBody": "अगर {email} के लिए कोई खाता मौजूद है, तो हमने पासवर्ड रीसेट के निर्देश भेज दिए हैं। लिंक 30 मिनट में समाप्त होता है और एक बार ही इस्तेमाल हो सकता है।",
  "auth.reset.useDifferentEmail": "दूसरा ईमेल इस्तेमाल करें",
  "auth.reset.backToSignIn": "साइन इन पर वापस जाएँ",
  "auth.reset.failedSendTitle": "लिंक नहीं भेजा जा सका",
  "auth.reset.chooseTitle": "नया पासवर्ड चुनें",
  "auth.reset.chooseDescription": "ऐसा पासवर्ड चुनें जो पहले इस्तेमाल न किया हो। बदलने के बाद आप हर जगह से साइन आउट हो जाएंगे।",
  "auth.reset.newPassword": "नया पासवर्ड",
  "auth.reset.confirmPassword": "नया पासवर्ड दोहराएँ",
  "auth.reset.submit": "पासवर्ड रीसेट करें",
  "auth.reset.strength": "पासवर्ड की मज़बूती",
  "auth.reset.strengthHint": "कम से कम 8 अक्षर, अक्षरों और अंकों के साथ।",
  "auth.reset.hint": "कम से कम 8 अक्षर, अक्षरों और अंकों के साथ।",
  "auth.reset.showPasswords": "पासवर्ड दिखाएँ",
  "auth.reset.hidePasswords": "पासवर्ड छिपाएँ",
  "auth.reset.invalidTitle": "रीसेट लिंक अमान्य या समाप्त",
  "auth.reset.invalidDescription": "रीसेट लिंक एक बार चलते हैं और भेजने के 30 मिनट बाद समाप्त हो जाते हैं।",
  "auth.reset.invalidAlertTitle": "हम इस लिंक को सत्यापित नहीं कर सके",
  "auth.reset.invalidAlertBody": "यह पासवर्ड रीसेट लिंक अमान्य है या समाप्त हो गया है। जारी रखने के लिए नया लिंक माँगें।",
  "auth.reset.requestNewLink": "नया लिंक माँगें",
  "auth.reset.success": "पासवर्ड रीसेट हो गया। अपने नए पासवर्ड से साइन इन करें।",
  "auth.reset.failedTitle": "पासवर्ड रीसेट नहीं हो सका",
  "auth.reset.mismatch": "पासवर्ड मेल नहीं खाते।",
  "auth.reset.tooShort": "कम से कम 8 अक्षर इस्तेमाल करें।",
  "auth.reset.tooLong": "अधिकतम 72 अक्षर इस्तेमाल करें।",
  "auth.reset.letterRequired": "कम से कम एक अक्षर शामिल करें।",
  "auth.reset.digitRequired": "कम से कम एक अंक शामिल करें।",
  "auth.reset.confirmRequired": "नया पासवर्ड दोबारा दर्ज करें।",

  // -- employee self-service (shell) -------------------------------------
  "ess.greeting.morning": "सुप्रभात",
  "ess.greeting.afternoon": "नमस्कार",
  "ess.greeting.evening": "शुभ संध्या",
  "ess.title": "मेरा वर्कस्पेस",
  "ess.tabs.overview": "अवलोकन",
  "ess.tabs.taxBenefits": "कर और लाभ",
  "ess.tabs.security": "सुरक्षा",

  // -- account preferences (language control) ----------------------------
  "prefs.language.title": "भाषा",
  "prefs.language.description": "समर्थित स्क्रीन पर लागू होती है। अनूदित न किया गया टेक्स्ट अंग्रेज़ी में रहता है।",
  "prefs.language.english": "English",
  "prefs.language.hindi": "हिन्दी",
};

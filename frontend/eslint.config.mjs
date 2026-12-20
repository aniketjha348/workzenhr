import nextCoreWebVitals from "eslint-config-next/core-web-vitals";
import nextTypescript from "eslint-config-next/typescript";
import { dirname } from "path";
import { fileURLToPath } from "url";

const __filename = fileURLToPath(import.meta.url);
const __dirname = dirname(__filename);

const eslintConfig = [...nextCoreWebVitals, ...nextTypescript, {
  rules: {
    // TypeScript rules
    "@typescript-eslint/no-explicit-any": "off",
    "@typescript-eslint/no-unused-vars": "off",
    "@typescript-eslint/no-non-null-assertion": "off",
    "@typescript-eslint/ban-ts-comment": "off",
    "@typescript-eslint/prefer-as-const": "off",
    "@typescript-eslint/no-unused-disable-directive": "off",
    
    // React rules
    "react-hooks/exhaustive-deps": "warn",
    "react-hooks/purity": "warn",
    "react/no-unescaped-entities": "off",
    "react/display-name": "off",
    "react/prop-types": "off",
    "react-compiler/react-compiler": "off",
    
    // Next.js rules
    "@next/next/no-img-element": "off",
    "@next/next/no-html-link-for-pages": "off",
    
    // General JavaScript rules
    "prefer-const": "off",
    "no-unused-vars": "off",
    "no-console": "off",
    "no-debugger": "off",
    "no-empty": "off",
    "no-irregular-whitespace": "off",
    "no-case-declarations": "off",
    "no-fallthrough": "off",
    "no-mixed-spaces-and-tabs": "off",
    "no-redeclare": "off",
    "no-undef": "off",
    "no-unreachable": "off",
    "no-useless-escape": "off",

    // Structural ratchet: the two 1100-line payroll tabs were split into
    // tab + helpers + dialogs modules. The largest file left is
    // payroll/types.ts at ~770 lines, so warn before anything grows past
    // 800 and a new giant component lands silently.
    "max-lines": ["warn", { max: 800, skipBlankLines: true, skipComments: true }],
  },
}, {
  // Enterprise token guardrail: app modules use shadow-xs + rounded-lg (8px).
  // shadow-sm / rounded-xl are reserved for marketing pages only.
  files: ["src/app/**/*.{ts,tsx}", "src/components/**/*.{ts,tsx}", "src/modules/**/*.{ts,tsx}"],
  // src/app/page.tsx is the server-rendered marketing homepage (the client app
  // shell moved to src/app/spa/page.tsx), so it is a marketing surface like
  // src/modules/marketing/** and may use the marketing rounded-xl / shadow-sm
  // tokens to stay visually consistent with the landing components it renders.
  ignores: ["src/modules/marketing/**", "src/app/page.tsx"],
  rules: {
    "no-restricted-syntax": [
      "error",
      {
        selector: "JSXAttribute[name.name='className'] Literal[value=/shadow-sm/]",
        message: "Use shadow-xs in app modules (enterprise token). shadow-sm is marketing-only.",
      },
      {
        selector: "JSXAttribute[name.name='className'] Literal[value=/rounded-xl/]",
        message: "Use rounded-lg in app modules (enterprise token). rounded-xl is marketing-only.",
      },
      {
        selector: "JSXAttribute[name.name='className'] TemplateElement[value.raw=/shadow-sm/]",
        message: "Use shadow-xs in app modules (enterprise token). shadow-sm is marketing-only.",
      },
      {
        selector: "JSXAttribute[name.name='className'] TemplateElement[value.raw=/rounded-xl/]",
        message: "Use rounded-lg in app modules (enterprise token). rounded-xl is marketing-only.",
      },
    ],
  },
}, {
  // Server-only AI gateway (fix round 1, I1): value imports of
  // lib/ai/neon-gateway are forbidden from client areas — that module
  // reads NEON_AI_API_KEY and has runtime browser guards, but lint is
  // the structural layer that stops the import at review time.
  // Type-only imports stay allowed (erased at compile time);
  // AIInsightPanel receives requestInsight injected from a server
  // action (C3), never by direct import.
  files: ["src/components/**/*.{ts,tsx}", "src/modules/**/*.{ts,tsx}"],
  rules: {
    "@typescript-eslint/no-restricted-imports": [
      "error",
      {
        patterns: [
          {
            group: ["**/lib/ai/neon-gateway"],
            allowTypeImports: true,
            message:
              "neon-gateway is server-only (reads NEON_AI_API_KEY). Client code may import types only — inject requestInsight from a server action instead (see AIInsightPanel).",
          },
        ],
      },
    ],
  },
}, {
  // The line budget targets shipped components; fixture-heavy test files
  // (e.g. widget characterization suites) are legitimately long.
  files: ["**/*.test.{ts,tsx}", "tests/**/*.{ts,tsx}"],
  rules: { "max-lines": "off" },
}, {
  ignores: ["node_modules/**", ".next/**", ".next2/**", "out/**", "build/**", "next-env.d.ts", "examples/**", "skills", ".agents/**", ".superpowers/**"]
}];

export default eslintConfig;

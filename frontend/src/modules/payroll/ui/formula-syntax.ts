// Client-side syntax check for the payroll formula DSL, mirroring the backend
// PayrollFormula grammar (numbers, + - * /, comparisons, parentheses, unary
// signs, MIN/MAX/IF and BASIC/GROSS/CTC/RUNNING plus earlier component keys).
// The backend remains authoritative; this only helps the admin catch mistakes
// while editing a salary template.

export type FormulaCheck = { ok: true } | { ok: false; error: string };

const BUILT_IN_VARIABLES = new Set(["BASIC", "GROSS", "CTC", "RUNNING"]);
const FUNCTIONS = new Set(["MIN", "MAX", "IF"]);

interface Token {
  type: "number" | "ident" | "op" | "lparen" | "rparen" | "comma";
  value: string;
}

class FormulaSyntaxError extends Error {}

function tokenize(input: string): Token[] {
  const tokens: Token[] = [];
  let i = 0;
  while (i < input.length) {
    const ch = input[i];
    if (/\s/.test(ch)) {
      i += 1;
      continue;
    }
    if (/[0-9]/.test(ch) || (ch === "." && /[0-9]/.test(input[i + 1] ?? ""))) {
      let j = i;
      while (j < input.length && /[0-9.]/.test(input[j])) j += 1;
      const text = input.slice(i, j);
      if (!/^\d+(\.\d+)?$/.test(text) && !/^\.\d+$/.test(text)) {
        throw new FormulaSyntaxError(`Invalid number "${text}".`);
      }
      tokens.push({ type: "number", value: text });
      i = j;
      continue;
    }
    if (/[A-Za-z_]/.test(ch)) {
      let j = i;
      while (j < input.length && /[A-Za-z0-9_]/.test(input[j])) j += 1;
      tokens.push({ type: "ident", value: input.slice(i, j) });
      i = j;
      continue;
    }
    const two = input.slice(i, i + 2);
    if ([">=", "<=", "==", "!="].includes(two)) {
      tokens.push({ type: "op", value: two });
      i += 2;
      continue;
    }
    if (["+", "-", "*", "/", ">", "<"].includes(ch)) {
      tokens.push({ type: "op", value: ch });
      i += 1;
      continue;
    }
    if (ch === "(") {
      tokens.push({ type: "lparen", value: "(" });
      i += 1;
      continue;
    }
    if (ch === ")") {
      tokens.push({ type: "rparen", value: ")" });
      i += 1;
      continue;
    }
    if (ch === ",") {
      tokens.push({ type: "comma", value: "," });
      i += 1;
      continue;
    }
    throw new FormulaSyntaxError(`Unexpected character "${ch}".`);
  }
  return tokens;
}

/**
 * Checks formula syntax and variable references for a template line.
 * `earlierComponentKeys` are the component keys of lines evaluated before
 * this one (the engine has no forward or self references).
 */
export function validatePayrollFormula(
  expression: string,
  earlierComponentKeys: string[] = [],
): FormulaCheck {
  const input = expression.trim();
  if (!input) return { ok: false, error: "Enter a formula." };
  const allowedKeys = new Set(
    earlierComponentKeys.map((key) => key.trim().toUpperCase()).filter(Boolean),
  );
  try {
    const tokens = tokenize(input);
    let index = 0;
    const peek = () => tokens[index];
    const next = () => {
      const token = tokens[index];
      if (!token) throw new FormulaSyntaxError("Unexpected end of formula.");
      index += 1;
      return token;
    };
    const expect = (type: Token["type"], label: string) => {
      const token = next();
      if (token.type !== type) {
        throw new FormulaSyntaxError(`Expected ${label} before "${token.value}".`);
      }
      return token;
    };
    const parseExpression = (): void => {
      parseComparison();
    };
    const parseComparison = (): void => {
      parseAdditive();
      const token = peek();
      if (token?.type === "op" && [">", "<", ">=", "<=", "==", "!="].includes(token.value)) {
        index += 1;
        parseAdditive();
      }
    };
    const parseAdditive = (): void => {
      parseMultiplicative();
      while (peek()?.type === "op" && (peek().value === "+" || peek().value === "-")) {
        index += 1;
        parseMultiplicative();
      }
    };
    const parseMultiplicative = (): void => {
      parseUnary();
      while (peek()?.type === "op" && (peek().value === "*" || peek().value === "/")) {
        index += 1;
        parseUnary();
      }
    };
    const parseUnary = (): void => {
      const token = peek();
      if (token?.type === "op" && (token.value === "-" || token.value === "+")) {
        index += 1;
        parseUnary();
        return;
      }
      parsePrimary();
    };
    const parsePrimary = (): void => {
      const token = next();
      if (token.type === "number") return;
      if (token.type === "lparen") {
        parseExpression();
        expect("rparen", '")"');
        return;
      }
      if (token.type !== "ident") {
        throw new FormulaSyntaxError(`Unexpected "${token.value}".`);
      }
      const upper = token.value.toUpperCase();
      if (peek()?.type === "lparen") {
        if (!FUNCTIONS.has(upper)) {
          throw new FormulaSyntaxError(`Unknown function "${token.value}". Use MIN, MAX or IF.`);
        }
        index += 1; // consume "("
        const argCount = upper === "IF" ? 3 : 2;
        for (let arg = 0; arg < argCount; arg += 1) {
          if (arg > 0) expect("comma", '","');
          parseExpression();
        }
        expect("rparen", '")"');
        return;
      }
      if (BUILT_IN_VARIABLES.has(upper) || allowedKeys.has(upper)) return;
      throw new FormulaSyntaxError(
        `Unknown variable "${token.value}". Use BASIC, GROSS, CTC, RUNNING or a component key from an earlier line.`,
      );
    };
    parseExpression();
    const trailing = peek();
    if (trailing) {
      throw new FormulaSyntaxError(`Unexpected "${trailing.value}" after the formula.`);
    }
    return { ok: true };
  } catch (error) {
    if (error instanceof FormulaSyntaxError) {
      return { ok: false, error: error.message };
    }
    return { ok: false, error: "Enter a valid formula." };
  }
}

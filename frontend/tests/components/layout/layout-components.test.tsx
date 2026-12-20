import { describe, expect, test } from "bun:test";
import { render, screen, waitFor } from "@testing-library/react";
import { ThemeProvider } from "next-themes";

import { Breadcrumbs } from "@/components/shared/Breadcrumbs";
import { PageHeader } from "@/components/shared/PageHeader";
import { ThemeToggle } from "@/components/shared/ThemeToggle";
import { Logo } from "@/components/shared/Logo";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Section } from "@/components/layout/Section";
import { Container } from "@/components/layout/Container";

describe("PageHeader (A5 audit)", () => {
  test("renders a semantic <header> with h1 title, description and actions", () => {
    const { container } = render(
      <PageHeader title="Employees" description="People directory" actions={<button type="button">Add</button>} />,
    );
    expect(container.querySelector("header")).not.toBeNull();
    const heading = screen.getByRole("heading", { level: 1, name: "Employees" });
    expect(heading.tagName).toBe("H1");
    expect(screen.getByText("People directory")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Add" })).not.toBeNull();
  });

  test("root carries the border token and merges a caller className", () => {
    const { container } = render(<PageHeader title="Employees" className="custom-page-header" />);
    const header = container.querySelector("header");
    expect(header?.className).toContain("border-border");
    expect(header?.className).toContain("custom-page-header");
  });

  test("title block wraps long titles instead of overflowing (break-words)", () => {
    render(<PageHeader title="Supercalifragilisticexpialidociouslongwordwithoutspaces" />);
    const heading = screen.getByRole("heading", { level: 1 });
    expect(heading.className).toContain("break-words");
  });

  test("title/actions stack on mobile and sit side-by-side from sm (responsive stacking)", () => {
    const { container } = render(
      <PageHeader title="Employees" actions={<button type="button">Add</button>} />,
    );
    // h1 -> title block -> icon row -> outer row (flex-col / sm:flex-row).
    const row = screen.getByRole("heading", { level: 1 }).parentElement?.parentElement?.parentElement;
    expect(row?.className).toContain("flex-col");
    expect(row?.className).toContain("sm:flex-row");
    expect(container.querySelector("header")).not.toBeNull();
  });

  test("back button is type=button (never an implicit form submit) with a 24px min height", () => {
    render(<PageHeader title="Employee" backTo="/app/employees" />);
    const back = screen.getByRole("button", { name: /back/i });
    expect(back.getAttribute("type")).toBe("button");
    expect(back.className).toContain("min-h-6");
  });

  test("breadcrumbs suppress the back button when a trail is present", () => {
    render(
      <PageHeader
        title="Ananya Rao"
        backTo="/app/employees"
        breadcrumbs={[{ label: "Employees", to: "/app/employees" }, { label: "Ananya Rao" }]}
      />,
    );
    expect(screen.queryByRole("button", { name: /back/i })).toBeNull();
    expect(screen.getByRole("navigation", { name: "Breadcrumb" })).not.toBeNull();
  });
});

describe("Breadcrumbs (A5 audit)", () => {
  test("exposes a labelled nav landmark with an ordered list", () => {
    const { container } = render(
      <Breadcrumbs items={[{ label: "Employees", to: "/app/employees" }, { label: "Ananya Rao" }]} />,
    );
    const nav = screen.getByRole("navigation", { name: "Breadcrumb" });
    expect(nav.querySelector("ol")).not.toBeNull();
    expect(nav.querySelectorAll("li").length).toBe(3); // home + 2 crumbs
    expect(container.querySelector("ol")).not.toBeNull();
  });

  test("only the last crumb carries aria-current=page and it is never a self-link", () => {
    render(
      <Breadcrumbs
        items={[
          { label: "Employees", to: "/app/employees" },
          { label: "Ananya Rao", to: "/app/employees/42" },
        ]}
      />,
    );
    const current = screen.getByText("Ananya Rao");
    expect(current.getAttribute("aria-current")).toBe("page");
    expect(screen.queryByRole("link", { name: "Ananya Rao" })).toBeNull();
    expect(screen.getByRole("link", { name: "Employees" })).not.toBeNull();
    expect(screen.getByRole("link", { name: "Employees" }).getAttribute("href")).toContain("/app/employees");
  });

  test("non-last crumb without a target is plain text with no aria-current", () => {
    render(<Breadcrumbs items={[{ label: "People" }, { label: "Employees", to: "/app/employees" }, { label: "Ananya" }]} />);
    const people = screen.getByText("People");
    expect(people.getAttribute("aria-current")).toBeNull();
    expect(screen.queryByRole("link", { name: "People" })).toBeNull();
  });

  test("home crumb is an icon-only link named Home with decorative icon and separator", () => {
    const { container } = render(<Breadcrumbs items={[{ label: "Employees" }]} />);
    const home = screen.getByRole("link", { name: "Home" });
    const icon = home.querySelector("svg");
    expect(icon?.getAttribute("aria-hidden")).toBe("true");
    // Every separator chevron is decorative.
    const chevrons = container.querySelectorAll("svg[aria-hidden='true']");
    expect(chevrons.length).toBeGreaterThanOrEqual(2); // home icon + separator(s)
  });

  test("truncated crumbs expose their full label via title (link and current page)", () => {
    render(
      <Breadcrumbs
        items={[
          { label: "A very long department name that truncates", to: "/app/employees" },
          { label: "Another very long employee name here" },
        ]}
      />,
    );
    expect(screen.getByRole("link", { name: /very long department/ }).getAttribute("title")).toBe(
      "A very long department name that truncates",
    );
    expect(screen.getByText("Another very long employee name here").getAttribute("title")).toBe(
      "Another very long employee name here",
    );
  });

  test("touch targets: home is 24px (44px on small screens); crumb links are at least 24px tall", () => {
    render(<Breadcrumbs items={[{ label: "Employees", to: "/app/employees" }, { label: "Ananya" }]} />);
    const home = screen.getByRole("link", { name: "Home" });
    expect(home.className).toContain("h-6");
    expect(home.className).toContain("w-6");
    expect(home.className).toContain("max-sm:h-11");
    expect(home.className).toContain("max-sm:w-11");
    const link = screen.getByRole("link", { name: "Employees" });
    expect(link.className).toContain("min-h-6");
    expect(link.className).toContain("max-sm:min-h-11");
    expect(link.className).toContain("truncate");
  });

  test("empty trail with no home renders nothing — no empty breadcrumb landmark", () => {
    const { container } = render(<Breadcrumbs items={[]} homeTo={null} />);
    expect(container.querySelector("nav")).toBeNull();
    expect(container.firstChild).toBeNull();
  });

  test("homeTo=null omits the home crumb (characterization)", () => {
    render(<Breadcrumbs items={[{ label: "Employees" }]} homeTo={null} />);
    expect(screen.queryByRole("link", { name: "Home" })).toBeNull();
    expect(screen.getByText("Employees").getAttribute("aria-current")).toBe("page");
  });

  test("empty items with a home target renders only the home link, nothing current (characterization)", () => {
    render(<Breadcrumbs items={[]} />);
    expect(screen.getByRole("link", { name: "Home" })).not.toBeNull();
    expect(screen.queryByText(/aria-current/)).toBeNull();
    expect(document.querySelector("[aria-current]")).toBeNull();
  });
});

describe("ThemeToggle (A5 audit)", () => {
  test("is a named toggle button exposing pressed state; icons are decorative", () => {
    render(<ThemeToggle />);
    const btn = screen.getByRole("button", { name: /toggle theme/i });
    expect(btn.getAttribute("aria-pressed")).not.toBeNull();
    const icons = btn.querySelectorAll("svg");
    expect(icons.length).toBeGreaterThanOrEqual(2);
    icons.forEach((icon) => expect(icon.getAttribute("aria-hidden")).toBe("true"));
    expect(btn.className).toContain("focus-visible:ring");
    expect(btn.className).toContain("focus-visible:ring-ring");
  });

  test("aria-pressed reflects the dark theme when resolved dark", async () => {
    render(
      <ThemeProvider attribute="class" defaultTheme="dark" enableSystem={false}>
        <ThemeToggle />
      </ThemeProvider>,
    );
    const btn = screen.getByRole("button", { name: /toggle theme/i });
    await waitFor(() => expect(btn.getAttribute("aria-pressed")).toBe("true"));
  });
});

describe("Logo / UserAvatar (A5 characterization)", () => {
  test("Logo renders the wordmark with a decorative mark", () => {
    const { container } = render(<Logo name="Acme HR" />);
    expect(screen.getByText("Acme HR")).not.toBeNull();
    const mark = container.querySelector("svg");
    expect(mark?.getAttribute("aria-hidden")).toBe("true");
    expect(mark?.getAttribute("focusable")).toBe("false");
  });

  test("UserAvatar shows initials, is decorative, and falls back for missing names", () => {
    const { container, rerender } = render(<UserAvatar name="Ananya Rao" />);
    const avatar = container.firstChild as HTMLElement;
    expect(avatar.textContent).toBe("AR");
    expect(avatar.getAttribute("aria-hidden")).toBe("true");
    expect(avatar.className).toContain("bg-");
    expect(avatar.className).toContain("-subtle");

    rerender(<UserAvatar name={null} />);
    expect((container.firstChild as HTMLElement).textContent).toBe("?");

    rerender(<UserAvatar name="ananya" />);
    expect((container.firstChild as HTMLElement).textContent).toBe("A");
  });
});

describe("Section (A5 new wrapper)", () => {
  test("renders a semantic <section> labelled by its h2 heading by default", () => {
    const { container } = render(
      <Section title="Team" description="People in this workspace">
        <p>Body</p>
      </Section>,
    );
    const section = container.querySelector("section");
    expect(section).not.toBeNull();
    const heading = screen.getByRole("heading", { level: 2, name: "Team" });
    expect(heading.tagName).toBe("H2");
    expect(heading.id).not.toBe("");
    expect(section?.getAttribute("aria-labelledby")).toBe(heading.id);
    expect(screen.getByText("People in this workspace")).not.toBeNull();
    expect(screen.getByText("Body")).not.toBeNull();
  });

  test("description is wired via aria-describedby to the section", () => {
    const { container } = render(
      <Section title="Team" description="People in this workspace">
        <p>Body</p>
      </Section>,
    );
    const descId = screen.getByText("People in this workspace").id;
    expect(descId).not.toBe("");
    expect(container.querySelector("section")?.getAttribute("aria-describedby")).toBe(descId);
  });

  test("headingLevel=3 renders an h3 (hierarchy under an h2 parent)", () => {
    render(
      <Section title="Sub team" headingLevel={3}>
        <p>Body</p>
      </Section>,
    );
    const heading = screen.getByRole("heading", { level: 3, name: "Sub team" });
    expect(heading.tagName).toBe("H3");
  });

  test("actions render in the section header; header stacks on mobile, rows from sm", () => {
    render(
      <Section title="Team" actions={<button type="button">Invite</button>}>
        <p>Body</p>
      </Section>,
    );
    expect(screen.getByRole("button", { name: "Invite" })).not.toBeNull();
    const row = screen.getByRole("heading", { level: 2 }).parentElement?.parentElement;
    expect(row?.className).toContain("flex-col");
    expect(row?.className).toContain("sm:flex-row");
  });

  test("without a title there is no heading and no dangling aria-labelledby", () => {
    const { container } = render(
      <Section>
        <p>Body only</p>
      </Section>,
    );
    const section = container.querySelector("section");
    expect(section?.getAttribute("aria-labelledby")).toBeNull();
    expect(screen.queryByRole("heading")).toBeNull();
  });

  test("caller aria-label takes precedence over the generated labelledby", () => {
    const { container } = render(
      <Section title="Team" aria-label="People team">
        <p>Body</p>
      </Section>,
    );
    const section = container.querySelector("section");
    expect(section?.getAttribute("aria-label")).toBe("People team");
    expect(section?.getAttribute("aria-labelledby")).toBeNull();
  });

  test("merges a caller className onto the section", () => {
    const { container } = render(
      <Section title="Team" className="custom-section">
        <p>Body</p>
      </Section>,
    );
    expect(container.querySelector("section")?.className).toContain("custom-section");
  });
});

describe("Container (A5 new wrapper)", () => {
  test("defaults to the workspace shell width with responsive horizontal padding", () => {
    render(<Container>Content</Container>);
    const el = screen.getByText("Content");
    expect(el.className).toContain("mx-auto");
    expect(el.className).toContain("w-full");
    expect(el.className).toContain("max-w-[1600px]");
    expect(el.className).toContain("px-4");
    expect(el.className).toContain("sm:px-6");
    expect(el.className).toContain("lg:px-8");
  });

  test("size variants map to the documented max-width scale", () => {
    const cases: Array<[string, string]> = [
      ["sm", "max-w-2xl"],
      ["md", "max-w-3xl"],
      ["lg", "max-w-5xl"],
      ["xl", "max-w-6xl"],
      ["workspace", "max-w-[1600px]"],
      ["full", "max-w-none"],
    ];
    for (const [size, widthClass] of cases) {
      const { unmount } = render(<Container size={size as never}>Content</Container>);
      expect(screen.getByText("Content").className).toContain(widthClass);
      unmount();
    }
  });

  test("padded={false} drops the horizontal padding; className merges", () => {
    render(
      <Container padded={false} className="custom-container">
        Content
      </Container>,
    );
    const el = screen.getByText("Content");
    expect(el.className).not.toContain("px-4");
    expect(el.className).not.toContain("sm:px-6");
    expect(el.className).toContain("custom-container");
    expect(el.className).toContain("max-w-[1600px]");
  });
});

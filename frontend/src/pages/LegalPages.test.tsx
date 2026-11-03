import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { PrivacyPage } from "./PrivacyPage";
import { TermsPage } from "./TermsPage";

describe("Legal Pages", () => {
  it("renders a cautious pre-release privacy policy", () => {
    render(<PrivacyPage />);
    expect(screen.getByRole("heading", { name: "Privacy policy" })).toBeInTheDocument();
    expect(screen.getByText(/Information processed/i)).toBeInTheDocument();
    expect(screen.getByText(/Retention periods, deletion procedures/i)).toBeInTheDocument();
    expect(screen.getByText(/Draft for pre-release review/i)).toBeInTheDocument();
  });

  it("renders preliminary terms and keeps merge decisions with maintainers", () => {
    render(<TermsPage />);
    expect(screen.getByRole("heading", { name: "Terms and conditions" })).toBeInTheDocument();
    expect(screen.getByText(/Review recommendations are advisory/i)).toBeInTheDocument();
    expect(screen.getByText(/Qualified maintainers must independently inspect changes/i)).toBeInTheDocument();
  });
});

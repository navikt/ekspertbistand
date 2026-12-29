import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { MOCK_AVSLUTTET_SOKNAD_ID } from "../../mocks/handlers";
import { server } from "../../test/server";
import { renderSkjema } from "../../test/skjemaV2";
import { EKSPERTBISTAND_API_PATH } from "../utils/constants";

const avsluttetSiden = (id: string) => `/v2/skjema/${id}/avsluttet`;

class IngenObserver {
  observe() {}
  unobserve() {}
  disconnect() {}
}

beforeEach(() => {
  vi.stubGlobal("IntersectionObserver", IngenObserver);
  vi.stubGlobal("ResizeObserver", IngenObserver);
  URL.createObjectURL = vi.fn(() => "blob:brev");
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

const nokkeldata = (label: string) =>
  screen.queryAllByRole("term").find((term) => term.textContent === label)?.nextElementSibling ??
  null;

const ventPaStatus = (status: string) =>
  screen.findByRole("heading", { level: 2, name: status }, { timeout: 5000 });

describe("AvsluttetSoknadPage", () => {
  it("viser trukket søknad med nøkkeldata, lukket brevkort og søknaden", async () => {
    renderSkjema(avsluttetSiden(MOCK_AVSLUTTET_SOKNAD_ID.SOKNAD_TRUKKET));

    await ventPaStatus("Søknad trukket tilbake");
    expect(nokkeldata("Deltaker")).toHaveTextContent("Tora Trukket");
    expect(nokkeldata("Ekspert")).toHaveTextContent("Eva Ekspert");
    expect(nokkeldata("Arbeidsgiver")).toHaveTextContent("Eksempel Bedrift AS");
    expect(nokkeldata("Søkt beløp")).toHaveTextContent("50 000 kr");
    const kort = screen.getByRole("region", {
      name: "Nav har registrert at søknaden er trukket tilbake.",
    });
    expect(within(kort).getByText("20. oktober 2026")).toBeInTheDocument();
    expect(within(kort).getByRole("button", { expanded: false })).toBeInTheDocument();
    expect(screen.getByRole("region", { name: "Søknad sendt inn" })).toBeInTheDocument();
  });

  it("viser avvist søknad", async () => {
    renderSkjema(avsluttetSiden(MOCK_AVSLUTTET_SOKNAD_ID.SOKNAD_AVVIST));

    await ventPaStatus("Søknad avvist");
    expect(screen.getByRole("region", { name: "Nav har avvist søknaden" })).toBeInTheDocument();
  });

  it("henter brevet først når kortet åpnes", async () => {
    const brevKall: string[] = [];
    const lytter = ({ request }: { request: Request }) => {
      if (request.url.endsWith("/avslutt-uten-vedtak/brev-pdf")) brevKall.push(request.url);
    };
    server.events.on("request:start", lytter);
    try {
      renderSkjema(avsluttetSiden(MOCK_AVSLUTTET_SOKNAD_ID.SOKNAD_TRUKKET));

      await ventPaStatus("Søknad trukket tilbake");
      expect(brevKall).toHaveLength(0);

      const kort = screen.getByRole("region", {
        name: "Nav har registrert at søknaden er trukket tilbake.",
      });
      await userEvent.click(within(kort).getByRole("button", { expanded: false }));

      const lenke = await within(kort).findByRole("link", { name: "Søknad trukket tilbake.pdf" });
      expect(lenke).toHaveAttribute("href", "blob:brev");
      expect(brevKall).toHaveLength(1);
    } finally {
      server.events.removeListener("request:start", lytter);
    }
  });

  it("viser en feilmelding i kortet når brevet ikke kan hentes", async () => {
    server.use(
      http.get(`${EKSPERTBISTAND_API_PATH}/:id/avslutt-uten-vedtak/brev-pdf`, () =>
        HttpResponse.json({ message: "Gotenberg er nede" }, { status: 500 })
      )
    );
    renderSkjema(avsluttetSiden(MOCK_AVSLUTTET_SOKNAD_ID.SOKNAD_AVVIST));

    await ventPaStatus("Søknad avvist");
    const kort = screen.getByRole("region", { name: "Nav har avvist søknaden" });
    await userEvent.click(within(kort).getByRole("button", { expanded: false }));

    expect(
      await within(kort).findByText("Kunne ikke hente brevet akkurat nå. Prøv igjen senere.")
    ).toBeInTheDocument();
  });

  it("går til kvitteringen når søknaden ikke er trukket eller avvist", async () => {
    server.use(
      http.get(`${EKSPERTBISTAND_API_PATH}/:id/avslutt-uten-vedtak`, () =>
        HttpResponse.json({ message: "avslutning uten vedtak ikke funnet" }, { status: 404 })
      )
    );
    renderSkjema(avsluttetSiden(MOCK_AVSLUTTET_SOKNAD_ID.SOKNAD_TRUKKET));

    expect(
      await screen.findByRole("region", { name: "Søknad sendt inn" }, { timeout: 5000 })
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { level: 2, name: "Søknad trukket tilbake" })
    ).not.toBeInTheDocument();
  });
});

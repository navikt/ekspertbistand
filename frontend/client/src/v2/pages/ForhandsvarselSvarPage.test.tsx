import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes, useLocation } from "react-router";
import { SWRConfig } from "swr";
import { afterEach, describe, expect, it, vi } from "vitest";
import ForhandsvarselSvarPage from "./ForhandsvarselSvarPage";
import {
  refusjonsforhandsvarselPath,
  type Refusjonsforhandsvarsel,
} from "../api/refusjonsforhandsvarsel";

const soknadId = "sak-1";
const refusjonskravId = "krav-1";
const statusPath = refusjonsforhandsvarselPath(soknadId, refusjonskravId);
const svarPath = `${statusPath}/svar`;
const svarmulighet: Refusjonsforhandsvarsel = {
  id: "varsel-1",
  status: "SENDT",
  begrunnelseArbeidsgiver: "Mulig grunn til avslag.",
  sendtTidspunkt: "2026-01-01T10:00:00Z",
  svarfrist: "2020-01-01",
  journalfoert: true,
  varslet: true,
  kanSvare: true,
  stengtArsak: null,
  svar: null,
};

const svarstatus = (endringer: Partial<Refusjonsforhandsvarsel> = {}) => ({
  ...svarmulighet,
  ...endringer,
});

const jsonResponse = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });

function VedtakMottaker() {
  const { state } = useLocation();
  return (
    <>
      <p>V2-vedtak</p>
      <pre aria-label="Navigeringstilstand">{JSON.stringify(state)}</pre>
    </>
  );
}

const renderSvarside = (fetcher: (url: string, init?: RequestInit) => Promise<Response>) => {
  const fetchMock = vi
    .spyOn(globalThis, "fetch")
    .mockImplementation((input, init) => fetcher(String(input), init));

  const view = render(
    <MemoryRouter
      initialEntries={[`/v2/skjema/${soknadId}/refusjon/${refusjonskravId}/forhandsvarsel/svar`]}
    >
      <SWRConfig
        value={{
          provider: () => new Map(),
          shouldRetryOnError: false,
          revalidateOnFocus: false,
          revalidateOnReconnect: false,
        }}
      >
        <Routes>
          <Route
            path="/v2/skjema/:id/refusjon/:refusjonskravId/forhandsvarsel/svar"
            element={<ForhandsvarselSvarPage />}
          />
          <Route path="/v2/skjema/:id/vedtak" element={<VedtakMottaker />} />
        </Routes>
      </SWRConfig>
    </MemoryRouter>
  );

  return { ...view, fetchMock };
};

const fetcherWithStatus =
  (
    status: Refusjonsforhandsvarsel = svarstatus(),
    postResponse: Response = new Response(null, { status: 201 })
  ) =>
  async (url: string, init?: RequestInit): Promise<Response> => {
    if (url === statusPath && !init?.method) return jsonResponse(status);
    if (url === svarPath && init?.method === "POST") return postResponse;
    throw new Error(`Uventet API-kall: ${init?.method ?? "GET"} ${url}`);
  };

const velgFiler = async (container: HTMLElement, files: File[]) => {
  const filvelger = container.querySelector<HTMLInputElement>('input[type="file"]');
  if (!filvelger) throw new Error("Fant ikke filvelgeren for nye opplysninger");
  await userEvent.upload(filvelger, files);
};

const pdf = (filnavn: string) =>
  new File(["%PDF-1.4\n%%EOF\n"], filnavn, { type: "application/pdf" });

afterEach(() => {
  vi.restoreAllMocks();
});

describe("ForhandsvarselSvarPage", () => {
  it("sender tekst og valgfri PDF som multipart ved 201 og viser kvittering", async () => {
    const user = userEvent.setup();
    const file = pdf("nye-opplysninger.pdf");
    const { container, fetchMock } = renderSvarside(fetcherWithStatus());

    await user.type(
      await screen.findByRole("textbox", { name: "Nye opplysninger" }),
      "  Viktige opplysninger  "
    );
    await velgFiler(container, [file]);
    await user.click(screen.getByRole("button", { name: "Send inn" }));

    expect(await screen.findByText("V2-vedtak")).toBeInTheDocument();
    expect(screen.getByLabelText("Navigeringstilstand")).toHaveTextContent(
      JSON.stringify({ forhandsvarselSvarSendtInn: true })
    );

    const post = fetchMock.mock.calls.find(([, init]) => init?.method === "POST");
    expect(post?.[0]).toBe(svarPath);
    expect(post?.[1]?.headers).toBeUndefined();
    expect(post?.[1]?.body).toBeInstanceOf(FormData);
    const body = post?.[1]?.body;
    if (!(body instanceof FormData)) throw new Error("Mangler multipart-data for svaret");
    expect(Array.from(body.keys())).toEqual(["tekst", "filer"]);
    expect(body.get("tekst")).toBe("Viktige opplysninger");
    expect(body.getAll("filer")).toEqual([file]);
  });

  it("beholder tekst og fil ved 409 uten å vise kvittering", async () => {
    const user = userEvent.setup();
    const file = pdf("beholdt-vedlegg.pdf");
    let statusKall = 0;
    const { container, fetchMock } = renderSvarside(async (url, init) => {
      if (url === statusPath && !init?.method) {
        statusKall += 1;
        return jsonResponse(
          statusKall === 1 ? svarstatus() : svarstatus({ kanSvare: false, stengtArsak: "STENGT" })
        );
      }
      if (url === svarPath && init?.method === "POST") {
        return jsonResponse({ message: "Svarmuligheten er stengt" }, 409);
      }
      throw new Error(`Uventet API-kall: ${init?.method ?? "GET"} ${url}`);
    });

    const tekstfelt = await screen.findByRole("textbox", { name: "Nye opplysninger" });
    await user.type(tekstfelt, "Behold denne teksten");
    await velgFiler(container, [file]);
    await user.click(screen.getByRole("button", { name: "Send inn" }));

    expect(await screen.findByText(/Svarmuligheten kan være stengt/)).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Nye opplysninger" })).toHaveValue(
      "Behold denne teksten"
    );
    expect(screen.getByText("beholdt-vedlegg.pdf")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Send inn" })).toBeDisabled();
    expect(screen.queryByText("V2-vedtak")).not.toBeInTheDocument();
    expect(fetchMock.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(1);
    expect(statusKall).toBe(2);
  });

  it("viser hentefeil etter 409 og beholder skjema, tekst og fil", async () => {
    const user = userEvent.setup();
    const file = pdf("utkast-vedlegg.pdf");
    let statusKall = 0;
    const { container } = renderSvarside(async (url, init) => {
      if (url === statusPath && !init?.method) {
        statusKall += 1;
        if (statusKall === 1) return jsonResponse(svarstatus());
        throw new Error("Status utilgjengelig");
      }
      if (url === svarPath && init?.method === "POST") {
        return jsonResponse({ message: "Svarmuligheten er stengt" }, 409);
      }
      throw new Error(`Uventet API-kall: ${init?.method ?? "GET"} ${url}`);
    });

    const tekstfelt = await screen.findByRole("textbox", { name: "Nye opplysninger" });
    await user.type(tekstfelt, "Utkastet skal beholdes");
    await velgFiler(container, [file]);
    await user.click(screen.getByRole("button", { name: "Send inn" }));

    expect(await screen.findByText(/Kunne ikke hente oppdatert svarstatus/)).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Nye opplysninger" })).toHaveValue(
      "Utkastet skal beholdes"
    );
    expect(screen.getByText("utkast-vedlegg.pdf")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Oppdater svarstatus" })).toBeEnabled();
    expect(screen.queryByText("V2-vedtak")).not.toBeInTheDocument();
  });

  it("forklarer at svarmuligheten er lukket og viser ikke skjemaet", async () => {
    renderSvarside(fetcherWithStatus(svarstatus({ kanSvare: false, stengtArsak: "STENGT" })));

    expect(await screen.findByText(/Svarmuligheten er lukket/)).toBeInTheDocument();
    expect(screen.queryByRole("textbox", { name: "Nye opplysninger" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Send inn" })).not.toBeInTheDocument();
  });

  it("viser allerede innsendt svar uten å åpne nytt skjema", async () => {
    renderSvarside(
      fetcherWithStatus(
        svarstatus({
          kanSvare: false,
          svar: {
            id: "svar-1",
            tekst: "Svar er allerede sendt.",
            innsendtTidspunkt: "2026-01-05T12:00:00Z",
            vedlegg: [],
          },
        })
      )
    );

    expect(await screen.findByText(/Du har allerede sendt inn opplysninger/)).toBeInTheDocument();
    expect(screen.queryByRole("textbox", { name: "Nye opplysninger" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Send inn" })).not.toBeInTheDocument();
    expect(screen.queryByText("V2-vedtak")).not.toBeInTheDocument();
  });

  it("godtar nøyaktig 4000 tegn", async () => {
    const { fetchMock } = renderSvarside(fetcherWithStatus());
    const tekst = "x".repeat(4000);
    const tekstfelt = await screen.findByRole("textbox", { name: "Nye opplysninger" });

    fireEvent.change(tekstfelt, { target: { value: tekst } });
    expect(tekstfelt).toHaveValue(tekst);
    await userEvent.click(screen.getByRole("button", { name: "Send inn" }));
    expect(await screen.findByText("V2-vedtak")).toBeInTheDocument();

    const post = fetchMock.mock.calls.find(([, init]) => init?.method === "POST");
    const body = post?.[1]?.body;
    if (!(body instanceof FormData)) throw new Error("Mangler multipart-data for svaret");
    expect(body.get("tekst")).toBe(tekst);
  });

  it("avviser 4001 tegn uten å sende", async () => {
    const { fetchMock } = renderSvarside(fetcherWithStatus());
    const tekstfelt = await screen.findByRole("textbox", { name: "Nye opplysninger" });

    fireEvent.change(tekstfelt, { target: { value: "x".repeat(4001) } });
    await userEvent.click(screen.getByRole("button", { name: "Send inn" }));

    expect(
      await screen.findByText("Teksten kan ikke være lengre enn 4000 tegn.")
    ).toBeInTheDocument();
    expect(fetchMock.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(0);
  });

  it("godtar fem PDF-filer på inntil 10 MiB hver", async () => {
    const { container, fetchMock } = renderSvarside(fetcherWithStatus());
    const files = [
      new File([new Uint8Array(10 * 1024 * 1024)], "stor-men-tillatt.pdf", {
        type: "application/pdf",
      }),
      pdf("to.pdf"),
      pdf("tre.pdf"),
      pdf("fire.pdf"),
      pdf("fem.pdf"),
    ];

    await screen.findByRole("textbox", { name: "Nye opplysninger" });
    await velgFiler(container, files);
    expect(screen.getByText("stor-men-tillatt.pdf")).toBeInTheDocument();
    expect(screen.getByText("fem.pdf")).toBeInTheDocument();
    await userEvent.type(screen.getByRole("textbox", { name: "Nye opplysninger" }), "Opplysninger");
    await userEvent.click(screen.getByRole("button", { name: "Send inn" }));
    expect(await screen.findByText("V2-vedtak")).toBeInTheDocument();

    const post = fetchMock.mock.calls.find(([, init]) => init?.method === "POST");
    const body = post?.[1]?.body;
    if (!(body instanceof FormData)) throw new Error("Mangler multipart-data for svaret");
    expect(body.getAll("filer")).toHaveLength(5);
    expect((body.getAll("filer")[0] as File).size).toBe(10 * 1024 * 1024);
  });

  it("begrenser opplasting til fem PDF-filer", async () => {
    const { container, fetchMock } = renderSvarside(fetcherWithStatus());
    const files = Array.from({ length: 6 }, (_, index) => pdf(`fil-${index + 1}.pdf`));

    await screen.findByRole("textbox", { name: "Nye opplysninger" });
    await velgFiler(container, files);
    await userEvent.type(screen.getByRole("textbox", { name: "Nye opplysninger" }), "Opplysninger");
    for (let index = 1; index <= 5; index += 1) {
      expect(screen.getByText(`fil-${index}.pdf`)).toBeInTheDocument();
    }
    expect(screen.queryByText("fil-6.pdf")).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Send inn" }));

    expect(
      await screen.findByText("Rett filfeilene før du sender inn opplysningene.")
    ).toBeInTheDocument();
    expect(fetchMock.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(0);
  });

  it("avviser en PDF som er én byte større enn 10 MiB", async () => {
    const { container, fetchMock } = renderSvarside(fetcherWithStatus());
    const tooLarge = new File([new Uint8Array(10 * 1024 * 1024 + 1)], "for-stor.pdf", {
      type: "application/pdf",
    });

    await screen.findByRole("textbox", { name: "Nye opplysninger" });
    await velgFiler(container, [tooLarge]);
    await userEvent.type(screen.getByRole("textbox", { name: "Nye opplysninger" }), "Opplysninger");
    await userEvent.click(screen.getByRole("button", { name: "Send inn" }));

    expect(await screen.findByText(/for-stor\.pdf:/)).toBeInTheDocument();
    expect(
      screen.getByText("Rett filfeilene før du sender inn opplysningene.")
    ).toBeInTheDocument();
    expect(fetchMock.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(0);
  });
});

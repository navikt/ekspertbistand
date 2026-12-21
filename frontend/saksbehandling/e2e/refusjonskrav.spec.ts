import { expect, test } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { openMockedPage } from "./mock";

const sakId = "9c2f7a10-0000-4000-8000-000000002030";

test("kan kreve nytt refusjonskrav uten bekreftet sluttrapport", async ({ page }) => {
  await openMockedPage(page, `/oversikt/${sakId}?fane=refusjon`);
  const valg = page.getByRole("combobox", {
    name: "Kan refusjonskravet behandles med dokumentasjonen som er mottatt?",
  });
  await valg.selectOption("nei");
  await page.getByRole("button", { name: "Avvis, be arbeidsgiver sende på nytt" }).click();
  await expect(page.getByText("Velg minst én årsak.")).toBeVisible();
  await page.getByRole("checkbox", { name: "Annet", exact: true }).check();
  await expect(page.getByText(/Vennligst send refusjonskravet på nytt/)).toBeVisible();
  await expect(page.getByRole("textbox")).toHaveCount(0);
  await page.getByRole("checkbox", { name: "Dokumentet er ikke leselig" }).check();
  const uu = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze();
  expect(uu.violations).toEqual([]);
  await page.getByRole("button", { name: "Avvis, be arbeidsgiver sende på nytt" }).click();
  await expect(page.getByRole("heading", { name: "Refusjonskrav avvist" })).toBeVisible();
  await expect(page.getByText("Venter på nytt refusjonskrav", { exact: true })).toBeVisible();
  await expect(
    page.getByRole("heading", { name: "Ingen refusjonskrav til behandling" })
  ).toBeVisible();
  await expect(page.getByRole("tab", { name: "Refusjon", exact: true })).toBeVisible();
});

test("kontroll forsvinner når saken tildeles en annen mens skjemaet er åpent", async ({ page }) => {
  await openMockedPage(page, `/oversikt/${sakId}?fane=refusjon`);
  await page
    .getByRole("combobox", {
      name: "Kan refusjonskravet behandles med dokumentasjonen som er mottatt?",
    })
    .selectOption("nei");
  await page.evaluate(async (id) => {
    const { endreSak } = await import("/e2e/sakstilstand.ts");
    await endreSak(id, { saksbehandlerIdent: "Z999999" });
  }, sakId);
  await expect(
    page.getByRole("button", { name: "Avvis, be arbeidsgiver sende på nytt" })
  ).toHaveCount(0);
  await expect(
    page.getByText("Det er bare tildelt saksbehandler som kan vurdere refusjonskravet.")
  ).toBeVisible();
});

test("refusjonskrav beholdes når vurderingen fjerner oppgaven på sak 2006", async ({ page }) => {
  const sakMedOppgave = "9c2f7a10-0000-4000-8000-000000002006";
  await openMockedPage(page, `/oversikt/${sakMedOppgave}?fane=refusjon`);
  await page.getByRole("main").getByRole("button", { name: "Meny" }).click();
  await page.getByRole("menuitem", { name: "Overta som saksbehandler" }).click();
  await page
    .getByRole("combobox", {
      name: "Kan refusjonskravet behandles med dokumentasjonen som er mottatt?",
    })
    .selectOption("nei");
  await page.getByRole("checkbox", { name: "Dokumentet er ikke leselig" }).check();
  await page.getByRole("button", { name: "Avvis, be arbeidsgiver sende på nytt" }).click();
  await expect(page.getByRole("heading", { name: "Refusjonskrav avvist" })).toBeVisible();
  await expect(page.getByRole("tab", { name: "Refusjon", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Hent status på nytt" })).toHaveCount(0);
  await page.getByRole("tab", { name: "Sluttrapport", exact: true }).click();
  await page.getByRole("button", { name: "Registrer som mottatt" }).click();
  await expect(
    page.getByRole("heading", { name: "Sluttrapport registrert som mottatt" })
  ).toBeVisible();
  await expect(page.getByRole("tab", { name: "Sluttrapport", exact: true })).toBeVisible();
});

const kontrollvalg = (page: import("@playwright/test").Page) =>
  page.getByRole("combobox", {
    name: "Kan refusjonskravet behandles med dokumentasjonen som er mottatt?",
  });

test("kontrollert refusjonskrav venter på bekreftet sluttrapport", async ({ page }) => {
  await openMockedPage(page, `/oversikt/${sakId}?fane=refusjon`);
  await kontrollvalg(page).selectOption("ja");
  await page.getByRole("button", { name: "Neste" }).click();
  await expect(
    page.getByText(
      "Refusjonskravet er kontrollert. Det kan godkjennes når sluttrapporten er bekreftet."
    )
  ).toBeVisible();
  await expect(page.getByRole("button", { name: "Neste" })).toHaveCount(0);
  await expect(page.getByRole("radiogroup", { name: "Vurdering" })).toHaveCount(0);
  await expect(kontrollvalg(page)).toHaveValue("ja");
  await kontrollvalg(page).selectOption("nei");
  await expect(
    page.getByRole("button", { name: "Avvis, be arbeidsgiver sende på nytt" })
  ).toBeVisible();
});

test("kan godkjenne refusjonskrav og sende til beslutter", async ({ page }) => {
  await openMockedPage(page, "/oversikt/9c2f7a10-0000-4000-8000-000000002033?fane=refusjon");
  await kontrollvalg(page).selectOption("ja");
  await page.getByRole("button", { name: "Neste" }).click();
  await expect(page.getByRole("radio", { name: /Godkjenn med redusert beløp/ })).toBeEnabled();
  await expect(page.getByRole("radio", { name: /Avslå refusjonskrav/ })).toHaveCount(0);
  await page.getByRole("radio", { name: "Godkjenn refusjonskrav" }).check();
  await expect(page.getByText("Vurdering - godkjenn refusjonskrav")).toBeVisible();
  const uu = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze();
  expect(uu.violations).toEqual([]);
  await page.getByRole("button", { name: "Forrige" }).click();
  await expect(kontrollvalg(page)).toHaveValue("ja");
  await page.getByRole("button", { name: "Neste" }).click();
  await page.getByRole("button", { name: "Send til beslutter" }).click();
  const kvittering = page.getByRole("heading", {
    name: "Refusjonskrav - foreløpig vurdering sendt til beslutter",
  });
  await expect(kvittering).toBeVisible();
  await expect(kvittering).toBeFocused();
  await expect(
    page.getByRole("row", { name: "Vurdering Godkjenn refusjonskrav", exact: true })
  ).toBeVisible();
  await expect(page.getByRole("tab", { name: "Refusjon", exact: true })).toHaveCount(0);
  await page.getByRole("link", { name: "Tilbake til liste av saker" }).first().click();
  await expect(page).toHaveURL(/\/oversikt$/);
  await expect(page.getByRole("heading", { name: "Saker", exact: true })).toBeVisible();
  await page.goBack();
  await expect(
    page.getByRole("heading", { name: "Foreløpig vurdering sendt til beslutter", exact: true })
  ).toBeVisible();
  await expect(page.getByRole("button", { name: "Tildel meg som beslutter" })).toHaveCount(0);
  await expect(page.getByRole("tab", { name: "Refusjon", exact: true })).toBeVisible();
});

const klarSakId = "9c2f7a10-0000-4000-8000-000000002033";

test("avvist vurderingssending låser opp skjemaet når status hentes på nytt", async ({ page }) => {
  await openMockedPage(page, `/oversikt/${klarSakId}?fane=refusjon`);
  await kontrollvalg(page).selectOption("ja");
  await page.getByRole("button", { name: "Neste" }).click();
  await page.evaluate(async (id) => {
    const { avvisNesteVurderingssendingEtterStatusfeil } = await import("/e2e/sakstilstand.ts");
    avvisNesteVurderingssendingEtterStatusfeil(id);
  }, klarSakId);
  await page.getByRole("radio", { name: "Godkjenn refusjonskrav", exact: true }).check();
  await page.getByRole("button", { name: "Send til beslutter", exact: true }).click();
  await expect(page.getByText(/status kunne ikke bekreftes/)).toBeVisible();
  await page.evaluate(async (id) => {
    const { endreRefusjon } = await import("/e2e/sakstilstand.ts");
    await endreRefusjon(id, { innvilgetBelopKroner: 1 });
  }, klarSakId);
  await expect(
    page.getByRole("heading", { name: "Refusjonskravet kan ikke godkjennes fullt ut" })
  ).toBeVisible();
  await expect(page.getByRole("button", { name: "Send til beslutter", exact: true })).toHaveCount(
    0
  );
  await page.getByRole("button", { name: "Hent status på nytt", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "Vurderingen ble ikke sendt til beslutter" })
  ).toBeVisible();
  await expect(page.getByRole("button", { name: "Hent status på nytt" })).toHaveCount(0);
  await expect(
    page.getByRole("radio", { name: "Godkjenn refusjonskrav", exact: true })
  ).toBeEnabled();
  await page.getByRole("button", { name: "Forhåndsvis vurderingen på nytt" }).click();
  await page.getByRole("button", { name: "Send til beslutter", exact: true }).click();
  await expect(
    page.getByRole("heading", {
      name: "Refusjonskrav - foreløpig vurdering sendt til beslutter",
    })
  ).toBeVisible();
});

const begrunnelse = "Bare dokumenterte utgifter til ekspertbistand dekkes.";
const forhandsvarselBegrunnelse =
  "Utgiftene ser ikke ut til å gjelde nødvendig ekspertbistand. Send oss gjerne flere opplysninger.";
const avslagsbegrunnelse = "Utgiftene gjelder ikke nødvendig ekspertbistand.";
const belopFelt = (page: import("@playwright/test").Page) =>
  page.getByRole("textbox", { name: "Korrigert beløp", exact: true });
const begrunnelseFelt = (page: import("@playwright/test").Page) =>
  page.getByRole("textbox", { name: "Arbeidsgiver - tilpass begrunnelse" });

async function velgRedusert(page: import("@playwright/test").Page) {
  await openMockedPage(page, `/oversikt/${klarSakId}?fane=refusjon`);
  await kontrollvalg(page).selectOption("ja");
  await page.getByRole("button", { name: "Neste" }).click();
  await page.getByRole("radio", { name: "Godkjenn med redusert beløp", exact: true }).check();
}

async function forhandsvisRedusert(page: import("@playwright/test").Page, belop: string) {
  await belopFelt(page).fill(belop);
  await begrunnelseFelt(page).fill(begrunnelse);
  await page.getByRole("button", { name: "Forhåndsvis foreløpig vurdering" }).click();
  await expect(belopFelt(page)).toHaveAttribute("readonly", "");
  await expect(page.getByRole("button", { name: "Send til beslutter" })).toBeEnabled();
}

test("kan sende forhåndsvarsel, avslå refusjonskravet og fatte endelig avslagsvedtak", async ({
  page,
}) => {
  await openMockedPage(page, `/oversikt/${klarSakId}?fane=refusjon`);
  await kontrollvalg(page).selectOption("ja");
  await page.getByRole("button", { name: "Neste" }).click();
  const avslagsvalg = page.getByRole("radio", {
    name: "Avslå refusjonskrav",
    exact: true,
  });
  await expect(avslagsvalg).toHaveCount(0);

  await page.getByRole("radio", { name: "Send forhåndsvarsel", exact: true }).check();
  await page
    .getByRole("textbox", { name: "Begrunnelse for forhåndsvarselet", exact: true })
    .fill(forhandsvarselBegrunnelse);
  await page.getByRole("button", { name: "Forhåndsvis forhåndsvarselet" }).click();
  await expect(page.getByRole("button", { name: "Send forhåndsvarsel" })).toBeEnabled();
  expect(
    (await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze()).violations
  ).toEqual([]);
  await page.getByRole("button", { name: "Send forhåndsvarsel" }).click();
  await expect(page.getByRole("heading", { name: "Forhåndsvarsel sendt" })).toBeVisible();
  await expect(avslagsvalg).toBeEnabled();

  await page.getByRole("tab", { name: "Forhåndsvarsel", exact: true }).click();
  await expect(page).toHaveURL(/fane=forhandsvarsel/);
  await expect(page.getByRole("heading", { name: "Begrunnelse i forhåndsvarselet" })).toBeVisible();
  await expect(page.getByText(forhandsvarselBegrunnelse, { exact: true })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Originalt forhåndsvarsel" })).toBeVisible();
  await expect(page.getByText("Svar ikke mottatt", { exact: true })).toBeVisible();

  await page.getByRole("tab", { name: "Refusjon", exact: true }).click();
  await avslagsvalg.check();
  await page
    .getByRole("textbox", { name: "Begrunnelse for avslaget", exact: true })
    .fill(avslagsbegrunnelse);
  await page.getByRole("button", { name: "Forhåndsvis foreløpig vurdering" }).click();
  await expect(page.getByText("Vurdering - avslå refusjonskrav", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Send til beslutter" })).toBeEnabled();
  expect(
    (await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze()).violations
  ).toEqual([]);
  await page.getByRole("button", { name: "Send til beslutter" }).click();
  await expect(
    page.getByRole("heading", { name: "Avslagsvurdering sendt til beslutter", exact: true })
  ).toBeVisible();
  await expect(
    page.getByRole("row", { name: "Vurdering Avslå refusjonskrav", exact: true })
  ).toBeVisible();
  expect(
    (await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze()).violations
  ).toEqual([]);

  await page.getByRole("link", { name: "Tilbake til liste av saker" }).first().click();
  await expect(page).toHaveURL(/\/oversikt$/);
  await expect(page.getByRole("heading", { name: "Saker", exact: true })).toBeVisible();
  await page.goBack();
  await expect(
    page.getByRole("heading", { name: "Foreløpig vurdering sendt til beslutter", exact: true })
  ).toBeVisible();
  await page.evaluate(
    async ({ sakId, id, navn }) => {
      const { byttMockAnsatt } = await import("/e2e/sakstilstand.ts");
      await byttMockAnsatt(sakId, { id, navn });
    },
    { sakId: klarSakId, id: "B123456", navn: "Bea Beslutter" }
  );
  await page.getByRole("tab", { name: "Forhåndsvarsel", exact: true }).click();
  await expect(page.getByText(forhandsvarselBegrunnelse, { exact: true })).toBeVisible();
  await expect(page.getByText(/Svarmuligheten er stengt/)).toBeVisible();
  await expect(page.getByText("Svar ikke mottatt", { exact: true })).toBeVisible();
  await page.getByRole("tab", { name: "Refusjon", exact: true }).click();
  await page.getByRole("button", { name: "Tildel meg som beslutter" }).click();
  await expect(
    page.getByRole("button", { name: "Avslå refusjonskrav", exact: true })
  ).toBeVisible();
  await page.getByRole("button", { name: "Avslå refusjonskrav", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "Refusjonskrav avslått", exact: true })
  ).toBeVisible();
  await expect(page.getByRole("textbox", { name: "Begrunnelse for avslaget" })).toHaveValue(
    avslagsbegrunnelse
  );
  await expect(page.getByRole("link", { name: "Vedtak - refusjon.pdf" })).toBeVisible();
  expect(
    (await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze()).violations
  ).toEqual([]);
});

for (const tilskudd of [16000, null]) {
  test(`full godkjenning stoppes før brevforhåndsvisning når tilskuddet er ${tilskudd ?? "ukjent"}`, async ({
    page,
  }) => {
    await velgRedusert(page);
    await page.evaluate(
      async ({ sakId, innvilgetBelopKroner }) => {
        const { endreRefusjon } = await import("/e2e/sakstilstand.ts");
        await endreRefusjon(sakId, { innvilgetBelopKroner });
      },
      { sakId: klarSakId, innvilgetBelopKroner: tilskudd }
    );
    const brevforesporsler: string[] = [];
    page.on("request", (request) => {
      if (request.url().includes("/forelopig-vurdering/brev")) {
        brevforesporsler.push(request.url());
      }
    });
    await page.getByRole("radio", { name: "Godkjenn refusjonskrav", exact: true }).check();
    await expect(
      page.getByRole("heading", { name: "Refusjonskravet kan ikke godkjennes fullt ut" })
    ).toBeVisible();
    await expect(
      page.getByText(
        tilskudd === null
          ? "Innvilget tilskudd mangler. Refusjonskravet kan ikke godkjennes før tilskuddsbeløpet er tilgjengelig."
          : "Beløpet i refusjonskravet er høyere enn innvilget tilskudd. Velg «Godkjenn med redusert beløp»."
      )
    ).toBeVisible();
    await expect(page.getByText("Vurdering - godkjenn refusjonskrav", { exact: true })).toHaveCount(
      0
    );
    await expect(page.getByRole("button", { name: "Send til beslutter" })).toBeDisabled();
    expect(brevforesporsler).toEqual([]);
    expect(
      (await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze()).violations
    ).toEqual([]);
    await page.evaluate(async (sakId) => {
      const { endreRefusjon } = await import("/e2e/sakstilstand.ts");
      await endreRefusjon(sakId, { innvilgetBelopKroner: 18400 });
    }, klarSakId);
    await expect(
      page.getByRole("heading", { name: "Refusjonskravet kan ikke godkjennes fullt ut" })
    ).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Send til beslutter" })).toBeEnabled();
    await expect(
      page.getByText("Vurdering - godkjenn refusjonskrav", { exact: true })
    ).toBeVisible();
    await expect.poll(() => brevforesporsler.length).toBeGreaterThan(0);
    if (tilskudd !== null) {
      await page.getByRole("radio", { name: "Godkjenn med redusert beløp", exact: true }).check();
      await expect(
        page.getByRole("heading", { name: "Refusjonskravet kan ikke godkjennes fullt ut" })
      ).toHaveCount(0);
      await forhandsvisRedusert(page, "15000");
    }
  });
}

async function aapneSakFraKvittering(page: import("@playwright/test").Page) {
  const kvittering = page.getByRole("heading", {
    name: "Refusjonskrav - foreløpig vurdering sendt til beslutter",
  });
  await expect(kvittering).toBeVisible();
  await expect(kvittering).toBeFocused();
  await expect(
    page.getByRole("row", { name: "Vurdering Godkjenn med redusert beløp", exact: true })
  ).toBeVisible();
  await page.getByRole("link", { name: "Tilbake til liste av saker" }).first().click();
  await expect(page).toHaveURL(/\/oversikt$/);
  await expect(page.getByRole("heading", { name: "Saker", exact: true })).toBeVisible();
  await page.goBack();
  await expect(
    page.getByRole("heading", { name: "Foreløpig vurdering sendt til beslutter", exact: true })
  ).toBeVisible();
}

test("redusert refusjon valideres, forhåndsvises og gir samme kvittering som full godkjenning", async ({
  page,
}) => {
  await velgRedusert(page);
  const forhandsvis = page.getByRole("button", { name: "Forhåndsvis foreløpig vurdering" });
  await forhandsvis.click();
  await expect(belopFelt(page)).toBeFocused();
  await expect(
    page.getByText("Skriv en begrunnelse til arbeidsgiver.", { exact: true })
  ).toBeVisible();
  await begrunnelseFelt(page).fill(begrunnelse);
  for (const belop of ["0", "-1", "1.5", "18400", "18401"]) {
    await belopFelt(page).fill(belop);
    await forhandsvis.click();
    await expect(belopFelt(page)).toHaveAttribute("aria-invalid", "true");
    await expect(page.getByRole("button", { name: "Send til beslutter" })).toHaveCount(0);
  }
  await belopFelt(page).fill("15000");
  await begrunnelseFelt(page).fill("x".repeat(4001));
  await forhandsvis.click();
  await expect(
    page.getByText("Begrunnelsen kan ha maks 4000 tegn.", { exact: true })
  ).toBeVisible();
  await forhandsvisRedusert(page, "15000");
  expect(
    (await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze()).violations
  ).toEqual([]);
  await page.getByRole("button", { name: "Forrige" }).click();
  await expect(belopFelt(page)).toHaveValue("15000");
  await expect(begrunnelseFelt(page)).toHaveValue(begrunnelse);
  await expect(belopFelt(page)).not.toHaveAttribute("readonly", "");
  await expect(page.getByRole("button", { name: "Send til beslutter" })).toHaveCount(0);
  await forhandsvisRedusert(page, "14000");
  await page.getByRole("button", { name: "Send til beslutter" }).click();
  await aapneSakFraKvittering(page);
  await expect(belopFelt(page)).toHaveValue("14000");
  await expect(begrunnelseFelt(page)).toHaveValue(begrunnelse);
  await expect(begrunnelseFelt(page)).toHaveAttribute("readonly", "");
});

test("redusert refusjon bevarer verdier ved retur og godkjennes etter ny innsending", async ({
  page,
}) => {
  await velgRedusert(page);
  await forhandsvisRedusert(page, "15000");
  await page.getByRole("button", { name: "Send til beslutter" }).click();
  await aapneSakFraKvittering(page);
  const bytt = (id: string, navn: string) =>
    page.evaluate(
      async ({ sakId, id, navn }) => {
        const { byttMockAnsatt } = await import("/e2e/sakstilstand.ts");
        await byttMockAnsatt(sakId, { id, navn });
      },
      { sakId: klarSakId, id, navn }
    );
  await bytt("B123456", "Bea Beslutter");
  await page.getByRole("button", { name: "Tildel meg som beslutter" }).click();
  await page.getByRole("button", { name: "Send i retur til saksbehandler" }).click();
  const modal = page.getByRole("dialog", { name: "Send i retur til saksbehandler" });
  await modal.getByRole("checkbox", { name: "Feil i fakta" }).check();
  await modal.getByRole("textbox", { name: "Forklaring" }).fill("Kontroller beløpet på nytt.");
  await modal.getByRole("button", { name: "Send i retur" }).click();
  await expect(page.getByRole("heading", { name: "I retur av beslutter" })).toBeVisible();
  await bytt("S112233", "Silje Saksbehandler");
  await expect(belopFelt(page)).toHaveValue("15000");
  await expect(begrunnelseFelt(page)).toHaveValue(begrunnelse);
  expect(
    (await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze()).violations
  ).toEqual([]);
  await forhandsvisRedusert(page, "14000");
  await page.getByRole("button", { name: "Send til beslutter" }).click();
  await aapneSakFraKvittering(page);
  await bytt("B123456", "Bea Beslutter");
  await expect(belopFelt(page)).toHaveAttribute("readonly", "");
  await page.getByRole("button", { name: "Godkjenn", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "Refusjonskrav godkjent med redusert beløp" })
  ).toBeVisible();
  await expect(belopFelt(page)).toHaveValue("14000");
  await expect(begrunnelseFelt(page)).toHaveValue(begrunnelse);
});

test("PDF-feil beholder utkastet og krever ny forhåndsvisning før sending", async ({ page }) => {
  await velgRedusert(page);
  await page.evaluate(async (id) => {
    const { settRefusjonsbrevFeil } = await import("/e2e/sakstilstand.ts");
    settRefusjonsbrevFeil(id, true);
  }, klarSakId);
  await belopFelt(page).fill("15000");
  await begrunnelseFelt(page).fill(begrunnelse);
  await page.getByRole("button", { name: "Forhåndsvis foreløpig vurdering" }).click();
  await expect(page.getByRole("alert")).toContainText("Kunne ikke forhåndsvise brevet");
  await expect(belopFelt(page)).toHaveValue("15000");
  await expect(page.getByRole("button", { name: "Send til beslutter" })).toHaveCount(0);
  await page.evaluate(async (id) => {
    const { settRefusjonsbrevFeil } = await import("/e2e/sakstilstand.ts");
    settRefusjonsbrevFeil(id, false);
  }, klarSakId);
  await forhandsvisRedusert(page, "15000");
});

const tilBeslutningSakId = "9c2f7a10-0000-4000-8000-000000002031";

test("beslutter kan godkjenne refusjonskrav", async ({ page }) => {
  await openMockedPage(page, `/oversikt/${tilBeslutningSakId}?fane=refusjon`);
  await expect(
    page.getByRole("heading", { name: "Foreløpig vurdering sendt til beslutter", exact: true })
  ).toBeVisible();
  await expect(
    page.getByRole("link", { name: "Foreløpig vurdering - refusjon.pdf" })
  ).toHaveAttribute("href", /fattet=false$/);
  await page.getByRole("button", { name: "Tildel meg som beslutter" }).click();
  await expect(
    page.getByRole("heading", { name: "Foreløpig vurdering til godkjenning" })
  ).toBeVisible();
  const uu = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze();
  expect(uu.violations).toEqual([]);
  await page.getByRole("button", { name: "Godkjenn", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Refusjonskrav godkjent" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Vedtak - refusjon.pdf" })).toHaveAttribute(
    "href",
    /fattet=true$/
  );
  await expect(page.getByRole("link", { name: "Foreløpig vurdering - refusjon.pdf" })).toHaveCount(
    0
  );
  await expect(page.getByRole("tab", { name: "Refusjon", exact: true })).toBeVisible();
});

test("beslutter kan sende refusjonskrav i retur", async ({ page }) => {
  await openMockedPage(page, `/oversikt/${tilBeslutningSakId}?fane=refusjon`);
  await page.getByRole("button", { name: "Tildel meg som beslutter" }).click();
  await page.getByRole("button", { name: "Send i retur til saksbehandler" }).click();
  const modal = page.getByRole("dialog", { name: "Send i retur til saksbehandler" });
  await modal.getByRole("checkbox", { name: "Feil i fakta" }).check();
  await modal.getByRole("textbox", { name: "Forklaring" }).fill("Beløpet må sjekkes.");
  await modal.getByRole("button", { name: "Send i retur" }).click();
  await expect(page.getByRole("heading", { name: "I retur av beslutter" })).toBeVisible();
  await expect(page.getByText("Beløpet må sjekkes.")).toBeVisible();
  await expect(kontrollvalg(page)).toHaveCount(0);

  const returkort = page.locator('.aksel-base-alert[data-color="info"]').filter({
    has: page.getByRole("heading", { name: "I retur av beslutter" }),
  });
  await expect(returkort).toHaveCount(1);
  for (const width of [375, 768, 1280, 1920]) {
    await page.setViewportSize({ width, height: 1080 });
    await expect
      .poll(async () =>
        returkort.evaluate((kort) => {
          const forelder = kort.parentElement;
          if (!forelder) throw new Error("Returkortet mangler en forelder.");
          const stil = getComputedStyle(forelder);
          const tilgjengeligBredde =
            forelder.clientWidth -
            Number.parseFloat(stil.paddingLeft) -
            Number.parseFloat(stil.paddingRight);
          return Math.abs(kort.getBoundingClientRect().width - tilgjengeligBredde);
        })
      )
      .toBeLessThanOrEqual(1);
  }
});

test("viser godkjent refusjonskrav uten skjema", async ({ page }) => {
  await openMockedPage(page, "/oversikt/9c2f7a10-0000-4000-8000-000000002032?fane=refusjon");
  await expect(page.getByRole("heading", { name: "Refusjonskrav godkjent" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Vedtak - refusjon.pdf" })).toBeVisible();
  await expect(page.getByText("Bea Beslutter").first()).toBeVisible();
  await expect(kontrollvalg(page)).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Send til beslutter" })).toHaveCount(0);
});

for (const utfall of ["GODKJENN", "GODKJENN_REDUSERT"] as const) {
  test(`godkjentvisningen bruker vedtakets utfall og beløp ved ${utfall}`, async ({ page }) => {
    const godkjentSakId = "9c2f7a10-0000-4000-8000-000000002032";
    await openMockedPage(page, `/oversikt/${godkjentSakId}?fane=refusjon`);
    await expect(
      page.getByRole("heading", { name: "Refusjonskrav godkjent", exact: true })
    ).toBeVisible();
    await page.evaluate(
      async ({ sakId, utfall, begrunnelse }) => {
        const { endreRefusjon } = await import("/e2e/sakstilstand.ts");
        const response = await fetch(`/api/saksbehandling/v1/saker/${sakId}/refusjon`);
        if (!response.ok) throw new Error("Kunne ikke hente refusjonen til testen.");
        const refusjon: import("../src/hooks/useRefusjon").RefusjonStatusDto =
          await response.json();
        if (!refusjon.forelopigVurdering || !refusjon.vedtak) {
          throw new Error("Testen krever foreløpig vurdering og vedtak.");
        }
        await endreRefusjon(sakId, {
          forelopigVurdering: {
            ...refusjon.forelopigVurdering,
            utfall: utfall === "GODKJENN" ? "GODKJENN_REDUSERT" : "GODKJENN",
            godkjentBelopKroner: 17000,
            begrunnelseArbeidsgiver: begrunnelse,
          },
          vedtak: {
            ...refusjon.vedtak,
            utfall,
            godkjentBelopKroner: utfall === "GODKJENN_REDUSERT" ? 15000 : 18400,
          },
        });
      },
      { sakId: godkjentSakId, utfall, begrunnelse }
    );
    const redusert = utfall === "GODKJENN_REDUSERT";
    await expect(
      page.getByRole("heading", {
        name: redusert ? "Refusjonskrav godkjent med redusert beløp" : "Refusjonskrav godkjent",
        exact: true,
      })
    ).toBeVisible();
    await expect(
      page.getByText(
        redusert ? "Vurdering - godkjenn med redusert beløp" : "Vurdering - godkjenn refusjonskrav",
        { exact: true }
      )
    ).toBeVisible();
    if (redusert) {
      await expect(belopFelt(page)).toHaveValue("15000");
      await expect(belopFelt(page)).toHaveAttribute("readonly", "");
    } else {
      await expect(belopFelt(page)).toHaveCount(0);
      await expect(begrunnelseFelt(page)).toHaveCount(0);
    }
  });
}

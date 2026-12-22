import {
  ArrowLeftIcon,
  Buildings2Icon,
  CheckmarkCircleIcon,
  ChevronRightIcon,
  ClockDashedIcon,
  ExternalLinkIcon,
  FigureOutwardIcon,
  FileTextIcon,
  NotePencilIcon,
} from "@navikt/aksel-icons";
import {
  Accordion,
  Alert,
  BodyLong,
  BodyShort,
  Box,
  Button,
  CopyButton,
  Detail,
  ExpansionCard,
  HGrid,
  HStack,
  Heading,
  InfoCard,
  Label,
  Link,
  Loader,
  LocalAlert,
  Show,
  Tabs,
  VStack,
} from "@navikt/ds-react";
import { type ReactNode, useCallback, useId, useState } from "react";
import { Group, Panel } from "react-resizable-panels";
import { NavLink, useParams, useSearchParams } from "react-router";
import { AdressebeskyttelseTag } from "../components/AdressebeskyttelseTag";
import { EgenAnsattTag } from "../components/EgenAnsattTag";
import { DataRad, InfoKort } from "../components/InfoKort";
import KolonneSeparator from "../components/KolonneSeparator";
import PanelKnapp from "../components/PanelKnapp";
import Refusjonskontroll from "../components/Refusjonskontroll";
import RefusjonskravVisning from "../components/RefusjonskravVisning";
import RefusjonKvittering from "../components/refusjon/RefusjonKvittering";
import { SaksloggInnhold } from "../components/Sakslogg";
import Saksnotater from "../components/Saksnotater";
import Sluttrapportkontroll from "../components/Sluttrapportkontroll";
import SluttrapportVisning from "../components/SluttrapportVisning";
import Tildeling from "../components/Tildeling";
import VilkårItem from "../components/VilkårItem";
import { type PdfFil, PdfForhandsvisning, PdfForhandsvisningListe } from "../components/pdf";
import Beslutterhandlinger from "../components/beslutning/Beslutterhandlinger";
import ReturInfoKort from "../components/beslutning/ReturInfoKort";
import VedtakKvittering from "../components/beslutning/VedtakKvittering";
import ForelopigVedtakKvittering, {
  Kvitteringsvisning,
} from "../components/forelopigVedtak/ForelopigVedtakKvittering";
import AvsluttUtenVedtakKvittering from "../components/avslutt-uten-vedtak/AvsluttUtenVedtakKvittering";
import AvsluttUtenVedtakSkjema, {
  type AvsluttUtenVedtakSkjemaTilstand,
  nyttAvsluttUtenVedtakSkjema,
} from "../components/avslutt-uten-vedtak/AvsluttUtenVedtakSkjema";
import AvsluttUtenVedtakVisning from "../components/avslutt-uten-vedtak/AvsluttUtenVedtakVisning";
import { type AvsluttUtenVedtakInput, useAvsluttUtenVedtak } from "../hooks/useAvsluttUtenVedtak";
import ForelopigVedtakOppsummering from "../components/forelopigVedtak/ForelopigVedtakOppsummering";
import ForelopigVedtakSkjema, {
  type OppdaterSkjema,
} from "../components/forelopigVedtak/ForelopigVedtakSkjema";
import {
  type ForelopigVedtakSkjemaTilstand,
  formatPeriode,
  kostnadsstedNavn,
  startTilstand,
  tilstandFraForelopigVedtak,
} from "../components/forelopigVedtak/forelopigVedtak";
import { useBeslutning } from "../hooks/useBeslutning";
import { useForelopigVedtak } from "../hooks/useForelopigVedtak";
import { useSaksnotater } from "../hooks/useSaksnotater";
import { type Kostnadssted, useForelopigVedtakOppsett } from "../hooks/useForelopigVedtakOppsett";
import {
  type Refusjonsforhandsvarsel,
  type Refusjonsutfall,
  useRefusjon,
  useRefusjonsforhandsvarsel,
  useRefusjonsforhandsvarselBrev,
  refusjonsforhandsvarselSvarvedleggFilUrl,
} from "../hooks/useRefusjon";
import {
  type AvsluttUtenVedtakArsak,
  type ForelopigVedtak,
  type SakDetaljer,
  useSak,
} from "../hooks/useSak";
import { useSluttrapport } from "../hooks/useSluttrapport";
import { type Vilkår, useVilkår } from "../hooks/useVilkår";
import { useVilkårsvurdering } from "../hooks/useVilkårsvurdering";
import { useInnloggetAnsatt } from "../tilgang/useTilgang";
import type { HttpError } from "../utils/http";
import { formatFodselsnummer, formatOrganisasjonsnummer } from "../utils/formatNummer";
import { IKKE_TILGANG_TEKST, feilIdTekst, tilgangAvvistTekst } from "../utils/tilgangsfeil";
import {
  GOSYS_URL,
  MODIA_URL,
  OVERSIKT_PATH,
  arbeidsgiverSoknadUrl,
  isLokalBrukerbytteMulig,
  isMockEnabled,
} from "../utils/constants";
import styles from "./SakPage.module.css";

function formatDate(iso: string) {
  return new Intl.DateTimeFormat("nb-NO", {
    day: "numeric",
    month: "short",
    year: "numeric",
  }).format(new Date(iso));
}

function formatBeløp(beløp: string) {
  const tall = Number(beløp);
  return Number.isFinite(tall) ? `${tall.toLocaleString("nb-NO")} kr` : beløp;
}

function Spørsmål({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <VStack gap="space-4">
      <Label as="h3">{label}</Label>
      {children}
    </VStack>
  );
}

const DEMO_VEDLEGG: PdfFil[] = [
  { url: "/mock/eksempel.pdf", filnavn: "Eksempelfaktura.pdf", storrelse: 1472 },
];

type Fane = "vilkarsvurdering" | "forelopig-vedtak";
type SaksFane = "soknad" | "sluttrapport" | "refusjon" | "forhandsvarsel";

const tilSaksFane = (verdi: string | null): SaksFane =>
  verdi === "sluttrapport" || verdi === "refusjon" || verdi === "forhandsvarsel" ? verdi : "soknad";
type Kvitteringstilstand = { sakId: string } & (
  | { type: "forelopig-vedtak" | "vedtak" }
  | { type: "refusjon"; utfall: Refusjonsutfall }
  | { type: "avslutt-uten-vedtak"; arsak: AvsluttUtenVedtakArsak }
);

const nyttSkjema = (
  sakId: string,
  startdato: string,
  foreslattKostnadssted: string | null,
  returnertVedtak: ForelopigVedtak | null,
  kostnadsstedKanVelges: boolean
) =>
  returnertVedtak
    ? tilstandFraForelopigVedtak(
        sakId,
        startdato,
        returnertVedtak,
        foreslattKostnadssted,
        kostnadsstedKanVelges
      )
    : startTilstand(sakId, startdato, foreslattKostnadssted);

type ForelopigVedtakFaneProps = {
  sak: SakDetaljer;
  vilkår: Vilkår[];
  vilkårLaster: boolean;
  vilkårFeilet: boolean;
  tilstand: ForelopigVedtakSkjemaTilstand;
  oppdater: OppdaterSkjema;
  sendTilBeslutter: (input: NonNullable<ForelopigVedtakSkjemaTilstand["forhandsvisning"]>) => void;
  kostnadssteder: Kostnadssted[];
  isSaving: boolean;
  sendError: Error | null;
  godkjenn: () => void;
  beslutning: ReturnType<typeof useBeslutning>;
};

const erBeslutterPåSak = (sak: SakDetaljer, ansattId: string | undefined) =>
  !!ansattId && sak.status === "TIL_BESLUTNING" && sak.beslutterIdent === ansattId;

function ForelopigVedtakFane({
  sak,
  vilkår,
  vilkårLaster,
  vilkårFeilet,
  tilstand,
  oppdater,
  sendTilBeslutter,
  kostnadssteder,
  isSaving,
  sendError,
  godkjenn,
  beslutning,
}: ForelopigVedtakFaneProps) {
  const innloggetAnsatt = useInnloggetAnsatt();
  const erTildeltMeg = !!innloggetAnsatt && sak.saksbehandlerIdent === innloggetAnsatt.id;

  if (sak.forelopigVedtak && sak.vedtak) {
    return (
      <ForelopigVedtakOppsummering
        modus="sendt"
        fattet
        tittel={`Vedtak fattet av ${sak.vedtak.fattetAvNavn} ${formatDate(sak.vedtak.fattetTidspunkt)}`}
        sak={sak}
        vedtak={sak.forelopigVedtak}
        kostnadsstedNavn={sak.forelopigVedtak.kostnadsstedNavn}
      />
    );
  }

  if (sak.forelopigVedtak && sak.status === "TIL_BESLUTNING") {
    if (!erBeslutterPåSak(sak, innloggetAnsatt?.id)) {
      return (
        <ForelopigVedtakOppsummering
          modus="sendt"
          fattet={false}
          sak={sak}
          vedtak={sak.forelopigVedtak}
          kostnadsstedNavn={sak.forelopigVedtak.kostnadsstedNavn}
        />
      );
    }
    return (
      <VStack gap="space-32">
        <ForelopigVedtakOppsummering
          modus="sendt"
          fattet={false}
          tittel="Foreløpig vedtak til godkjenning"
          sak={sak}
          vedtak={sak.forelopigVedtak}
          kostnadsstedNavn={sak.forelopigVedtak.kostnadsstedNavn}
        />
        <Beslutterhandlinger
          forelopigVedtakVersjon={sak.forelopigVedtak.versjon}
          erInhabil={sak.forelopigVedtak.innstiltAvIdent === innloggetAnsatt?.id}
          onGodkjenn={godkjenn}
          onReturner={beslutning.returner}
          isSaving={beslutning.isSaving}
          error={beslutning.error}
          nullstillFeil={beslutning.nullstillFeil}
        />
      </VStack>
    );
  }

  if (sak.status === "UNDER_BEHANDLING" && erTildeltMeg) {
    if (vilkårLaster) return <Loader size="medium" title="Laster vilkår" />;
    if (vilkårFeilet) {
      return (
        <Alert variant="error" size="small">
          Kunne ikke hente vilkårene.
        </Alert>
      );
    }
    const alleVurdert =
      vilkår.length > 0 && vilkår.every((v) => v.vurdering.status !== "ikke_vurdert");
    if (!alleVurdert) {
      return (
        <Alert variant="info" size="small">
          Alle vilkår må vurderes før du kan fatte foreløpig vedtak.
        </Alert>
      );
    }
    if (tilstand.forhandsvisning) {
      const input = tilstand.forhandsvisning;
      return (
        <ForelopigVedtakOppsummering
          modus="forhandsvisning"
          sak={sak}
          vedtak={input}
          kostnadsstedNavn={kostnadsstedNavn(kostnadssteder, input.kostnadssted)}
          onForrige={() => oppdater({ forhandsvisning: null })}
          onSend={() => sendTilBeslutter(input)}
          isSaving={isSaving}
          error={sendError}
        />
      );
    }
    return (
      <ForelopigVedtakSkjema sak={sak} vilkår={vilkår} tilstand={tilstand} oppdater={oppdater} />
    );
  }

  if (!erTildeltMeg && (sak.status === "OPPRETTET" || sak.status === "UNDER_BEHANDLING")) {
    return (
      <Alert variant="info" size="small">
        Du må ha saken for å fatte foreløpig vedtak.
      </Alert>
    );
  }

  return <BodyShort>Foreløpig vedtak er ikke tilgjengelig ennå.</BodyShort>;
}

function feilmelding(error: HttpError | undefined) {
  switch (error?.status) {
    case 400:
      return "Lenken har en ugyldig saks-ID. Sjekk at du har kopiert hele lenken.";
    case 403:
      return IKKE_TILGANG_TEKST;
    case 404:
      return "Fant ikke saken.";
    case 503:
      return "Vi kunne ikke sjekke tilgangen din akkurat nå. Prøv igjen om litt.";
    default:
      return "Kunne ikke hente saken.";
  }
}

function Saksopplysninger({ soknad }: { soknad: SakDetaljer["soknad"] }) {
  const { ansatt, virksomhet, ekspert } = soknad;

  return (
    <VStack gap="space-32" minWidth="0">
      <InfoKort tittel="Arbeidsgiver">
        <HGrid columns="repeat(auto-fit, minmax(min(100%, 160px), 1fr))" gap="space-8 space-16">
          <DataRad label="Navn" value={virksomhet.virksomhetsnavn} />
          <DataRad label="Kontaktperson" value={virksomhet.kontaktperson.navn} />
          <DataRad label="Org.nr" value={virksomhet.virksomhetsnummer} />
          <DataRad label="E-post" value={virksomhet.kontaktperson.epost} />
          <DataRad label="Beliggenhetsadresse" value={virksomhet.beliggenhetsadresse ?? "–"} />
          <DataRad label="Telefon" value={virksomhet.kontaktperson.telefonnummer} />
        </HGrid>
      </InfoKort>

      <InfoKort tittel="Deltakere">
        <HGrid columns="repeat(auto-fit, minmax(min(100%, 160px), 1fr))" gap="space-8 space-16">
          <VStack gap="space-8" minWidth="0">
            <DataRad label="Navn" value={ansatt.navn} />
            <DataRad label="Fødselsnummer" value={ansatt.fnr} />
            <VStack gap="space-2" minWidth="0">
              <Label>Arbeidsforhold</Label>
              <Link href="#" target="_blank">
                <CheckmarkCircleIcon
                  aria-hidden
                  style={{ color: "var(--ax-text-success-decoration)" }}
                />
                Se Aa-registret
              </Link>
            </VStack>
          </VStack>
          <VStack gap="space-12" minWidth="0">
            <Link href={`${MODIA_URL}/sykefravær`} target="modia">
              Sykefraværshistorikk
            </Link>
            <Link href={`${MODIA_URL}/person`} target="modia">
              Personoversikt - Modia
            </Link>
            <Link href={`${MODIA_URL}/aktivitetsplan`} target="modia">
              Aktivitetsplan - Modia
            </Link>
            <Link href={GOSYS_URL} target="gosys">
              Gosys - personmappe
            </Link>
          </VStack>
        </HGrid>
      </InfoKort>

      <InfoKort tittel="Ekspert">
        <VStack gap="space-8" minWidth="0">
          <DataRad label="Navn" value={ekspert.navn} />
          <DataRad
            label="Godkjent utdanning/autorisasjon"
            value={ekspert.godkjentUtdanningEllerAutorisasjon.join(", ") || ekspert.kompetanse}
          />
          <DataRad
            label="Tilknyttet virksomhet"
            value={ekspert.virksomhetNavn ?? ekspert.virksomhet}
          />
          <DataRad label="Org.nr." value={ekspert.virksomhetOrgnr ?? "–"} />
        </VStack>
      </InfoKort>
    </VStack>
  );
}

function formatDatoTidspunkt(iso: string | null) {
  if (!iso) return "Ikke oppgitt";
  return new Intl.DateTimeFormat("nb-NO", {
    dateStyle: "long",
    timeStyle: "short",
  }).format(new Date(iso));
}

function ForhandsvarselVisning({
  sakId,
  refusjonskravId,
  forhandsvarsel,
  error,
  isLoading,
  hentStatusPåNytt,
  brev,
}: {
  sakId: string;
  refusjonskravId: string;
  forhandsvarsel: Refusjonsforhandsvarsel | null;
  error?: HttpError;
  isLoading: boolean;
  hentStatusPåNytt: () => Promise<unknown>;
  brev: { fil?: PdfFil; error: string | null; isLoading: boolean };
}) {
  if (isLoading) return <Loader size="medium" title="Laster forhåndsvarsel" />;
  if (error) {
    return (
      <LocalAlert status="error" role="alert">
        <LocalAlert.Header>
          <LocalAlert.Title>Kunne ikke hente forhåndsvarselet</LocalAlert.Title>
        </LocalAlert.Header>
        <LocalAlert.Content>Last siden på nytt og prøv igjen.</LocalAlert.Content>
      </LocalAlert>
    );
  }
  if (!forhandsvarsel || forhandsvarsel.status === "IKKE_SENDT") {
    return <BodyShort>Det er ikke sendt forhåndsvarsel for dette refusjonskravet.</BodyShort>;
  }
  if (forhandsvarsel.status === "BESTILT") {
    return (
      <InfoCard data-color="info" size="small">
        <InfoCard.Header icon={<FileTextIcon aria-hidden />}>
          <InfoCard.Title as="h3">Forhåndsvarselet er bestilt</InfoCard.Title>
        </InfoCard.Header>
        <InfoCard.Content>
          <VStack gap="space-8">
            <BodyShort>
              Brevet er ikke bekreftet tilgjengelig ennå. Hent status på nytt om litt.
            </BodyShort>
            <Button type="button" variant="secondary" onClick={() => void hentStatusPåNytt()}>
              Hent status på nytt
            </Button>
          </VStack>
        </InfoCard.Content>
      </InfoCard>
    );
  }
  if (forhandsvarsel.status === "FEILET") {
    return (
      <LocalAlert status="error" role="alert">
        <LocalAlert.Header>
          <LocalAlert.Title>Forhåndsvarselet ble ikke sendt</LocalAlert.Title>
        </LocalAlert.Header>
        <LocalAlert.Content>
          Brevet er ikke tilgjengelig for arbeidsgiver. Gå til refusjonskravet for å prøve igjen.
        </LocalAlert.Content>
      </LocalAlert>
    );
  }

  const vedlegg =
    forhandsvarsel.svar?.vedlegg.map((fil) => ({
      url: refusjonsforhandsvarselSvarvedleggFilUrl(sakId, refusjonskravId, fil.id),
      filnavn: fil.filnavn,
    })) ?? [];

  return (
    <VStack gap="space-24" align="start" padding="space-16" paddingBlock="space-32">
      <Heading level="2" size="small">
        Forhåndsvarsel
      </Heading>
      <InfoCard data-color="info" size="small">
        <InfoCard.Header icon={<FileTextIcon aria-hidden />}>
          <InfoCard.Title as="h3">Forhåndsvarsel sendt</InfoCard.Title>
        </InfoCard.Header>
        <InfoCard.Content>
          <VStack gap="space-8">
            <VStack gap="space-2">
              <Detail weight="semibold">Sendt</Detail>
              <Detail>{formatDatoTidspunkt(forhandsvarsel.sendtTidspunkt)}</Detail>
            </VStack>
            <VStack gap="space-2">
              <Detail weight="semibold">Svarfrist</Detail>
              <Detail>
                {forhandsvarsel.svarfrist
                  ? new Intl.DateTimeFormat("nb-NO", {
                      dateStyle: "long",
                      timeZone: "Europe/Oslo",
                    }).format(new Date(forhandsvarsel.svarfrist))
                  : "Ikke oppgitt"}
              </Detail>
            </VStack>
            {!forhandsvarsel.kanSvare && (
              <BodyShort>
                Svarmuligheten er stengt. Arbeidsgiver kan fortsatt lese varselet og svaret.
              </BodyShort>
            )}
          </VStack>
        </InfoCard.Content>
      </InfoCard>

      <VStack gap="space-8">
        <Heading level="3" size="xsmall">
          Begrunnelse i forhåndsvarselet
        </Heading>
        <BodyLong style={{ whiteSpace: "pre-line" }}>
          {forhandsvarsel.begrunnelseArbeidsgiver || "Begrunnelse mangler."}
        </BodyLong>
      </VStack>

      <VStack gap="space-8">
        <Heading level="3" size="xsmall">
          Originalt forhåndsvarsel
        </Heading>
        {brev.isLoading ? (
          <Loader size="small" title="Laster brevet" />
        ) : brev.error ? (
          <LocalAlert status="error" role="alert">
            <LocalAlert.Header>
              <LocalAlert.Title>Kunne ikke hente brevet</LocalAlert.Title>
            </LocalAlert.Header>
            <LocalAlert.Content>{brev.error}</LocalAlert.Content>
          </LocalAlert>
        ) : brev.fil ? (
          <PdfForhandsvisning bredde={360} fil={brev.fil} />
        ) : null}
      </VStack>

      <VStack gap="space-8">
        <Heading level="3" size="xsmall">
          Arbeidsgivers svar
        </Heading>
        {forhandsvarsel.svar ? (
          <VStack gap="space-16">
            <VStack gap="space-2">
              <Detail weight="semibold">Mottatt</Detail>
              <Detail>{formatDatoTidspunkt(forhandsvarsel.svar.innsendtTidspunkt)}</Detail>
            </VStack>
            <VStack gap="space-2">
              <Detail weight="semibold">Svar</Detail>
              <BodyLong style={{ whiteSpace: "pre-line" }}>{forhandsvarsel.svar.tekst}</BodyLong>
            </VStack>
            <VStack gap="space-8">
              <Heading level="4" size="xsmall">
                Vedlegg
              </Heading>
              {vedlegg.length ? (
                <PdfForhandsvisningListe filer={vedlegg} />
              ) : (
                <BodyShort>Ingen vedlegg.</BodyShort>
              )}
            </VStack>
          </VStack>
        ) : (
          <InfoCard data-color="info" size="small">
            <InfoCard.Content>
              <BodyShort>Svar ikke mottatt</BodyShort>
            </InfoCard.Content>
          </InfoCard>
        )}
      </VStack>
    </VStack>
  );
}

function SaksinnholdLayout({
  soknad,
  midtreStandardstorrelse,
  kontroll,
  children,
}: {
  soknad: SakDetaljer["soknad"];
  midtreStandardstorrelse: string;
  kontroll?: React.ReactNode;
  children: React.ReactNode;
}) {
  return (
    <VStack className={styles.saksinnhold} gap="space-16" padding="space-16" minWidth="0">
      <Show below="xl">
        <ExpansionCard size="small" defaultOpen={false} aria-label="Saksopplysninger">
          <ExpansionCard.Header>
            <ExpansionCard.Title as="span" size="small">
              Saksopplysninger
            </ExpansionCard.Title>
            <ExpansionCard.Description style={{ overflowWrap: "anywhere" }}>
              {soknad.virksomhet.virksomhetsnavn} · {soknad.ansatt.navn}
            </ExpansionCard.Description>
          </ExpansionCard.Header>
          <ExpansionCard.Content>
            <Box padding="space-16" minWidth="0">
              <Saksopplysninger soknad={soknad} />
            </Box>
          </ExpansionCard.Content>
        </ExpansionCard>
      </Show>
      <Group
        className={styles.saksinnholdGroup}
        orientation="horizontal"
        style={{ minHeight: "calc(100vh - 160px)" }}
      >
        <Show above="xl" asChild>
          <Panel defaultSize="25%" minSize="260px">
            <Box padding="space-16" paddingBlock="space-32" minWidth="0">
              <Saksopplysninger soknad={soknad} />
            </Box>
          </Panel>
        </Show>
        <KolonneSeparator />
        <Panel defaultSize={midtreStandardstorrelse} minSize="320px">
          {children}
        </Panel>
        {kontroll && (
          <>
            <KolonneSeparator />
            <Panel defaultSize="30%" minSize="260px">
              {kontroll}
            </Panel>
          </>
        )}
      </Group>
    </VStack>
  );
}

type Sidepanel = "logg" | "notat";

function SakSidepanel({
  id,
  tittel,
  ikon,
  children,
}: {
  id: string;
  tittel: string;
  ikon: ReactNode;
  children: ReactNode;
}) {
  const overskriftId = useId();
  return (
    <section id={id} aria-labelledby={overskriftId} className={styles.sidepanel}>
      <HStack className={styles.sidepanelHode} gap="space-8" align="center" wrap={false}>
        {ikon}
        <Heading id={overskriftId} level="2" size="xsmall">
          {tittel}
        </Heading>
      </HStack>
      <Box padding="space-16">{children}</Box>
    </section>
  );
}

export default function SakPage() {
  const { sakId: sakIdParam } = useParams<{ sakId: string }>();
  const { sak, error, isLoading } = useSak(sakIdParam ?? "");
  const sakId = sak?.sakId;
  const erArenaSak = sak?.kildeTilBehandling === "ARENA";
  const {
    vilkår,
    error: vilkårError,
    isLoading: vilkårLaster,
  } = useVilkår(erArenaSak ? undefined : sakId);
  const innloggetAnsatt = useInnloggetAnsatt();
  const kanRedigereVilkår =
    sak?.status === "UNDER_BEHANDLING" &&
    !!innloggetAnsatt &&
    sak.saksbehandlerIdent === innloggetAnsatt.id;
  const {
    lagreVurdering,
    isSaving,
    error: lagreError,
  } = useVilkårsvurdering(sakId ?? "", kanRedigereVilkår);
  const [tildelingError, setTildelingError] = useState<Error | null>(null);
  const [sidepanel, setSidepanel] = useState<Sidepanel | null>(null);
  const visSidepanel = sidepanel === "logg" || (sidepanel === "notat" && !erArenaSak);
  const sidepanelId = useId();
  const saksnotater = useSaksnotater(sakId && !erArenaSak ? sakId : null);
  const forelopigVedtak = useForelopigVedtak(sakId ?? "");
  const beslutning = useBeslutning(sakId ?? "");
  const { oppsett: forelopigVedtakOppsett } = useForelopigVedtakOppsett(kanRedigereVilkår);
  const kostnadssteder = forelopigVedtakOppsett?.kostnadssteder;
  const kostnadsstedKanVelges = forelopigVedtakOppsett?.kostnadsstedKanVelges ?? false;
  const [valgtFane, setValgtFane] = useState<{ sakId: string; fane: Fane } | null>(null);
  const [searchParams, setSearchParams] = useSearchParams();
  const visSluttrapportFane = !erArenaSak && !!sak?.harSluttrapport;
  const visRefusjonFane = !erArenaSak && !!sak?.harRefusjonskrav;
  const ønsketSaksFane = tilSaksFane(searchParams.get("fane"));
  const {
    refusjon,
    error: refusjonError,
    isLoading: refusjonLaster,
  } = useRefusjon(sakId ?? "", visRefusjonFane);
  const {
    forhandsvarsel,
    error: forhandsvarselError,
    isLoading: forhandsvarselLaster,
    hentStatusPåNytt: hentForhandsvarselStatusPåNytt,
  } = useRefusjonsforhandsvarsel(
    sakId ?? "",
    refusjon?.refusjonskravId ?? "",
    visRefusjonFane && !!refusjon
  );
  const visForhandsvarselFane =
    visRefusjonFane &&
    ((!!forhandsvarsel && forhandsvarsel.status !== "IKKE_SENDT") ||
      searchParams.get("fane") === "forhandsvarsel" ||
      (forhandsvarselLaster && ønsketSaksFane === "forhandsvarsel"));
  // Fanen fra URL-en brukes bare når saken har noe å vise i den.
  const saksFane: SaksFane =
    (ønsketSaksFane === "sluttrapport" && visSluttrapportFane) ||
    (ønsketSaksFane === "refusjon" && visRefusjonFane) ||
    (ønsketSaksFane === "forhandsvarsel" &&
      visRefusjonFane &&
      ((!!forhandsvarsel && forhandsvarsel.status !== "IKKE_SENDT") ||
        forhandsvarselLaster ||
        !!forhandsvarselError))
      ? ønsketSaksFane
      : "soknad";
  const setSaksFane = (nyFane: SaksFane) =>
    setSearchParams(
      (forrige) => {
        const neste = new URLSearchParams(forrige);
        if (nyFane === "soknad") neste.delete("fane");
        else neste.set("fane", nyFane);
        return neste;
      },
      { replace: true }
    );
  const refusjonForhandsvarselBrev = useRefusjonsforhandsvarselBrev(
    sakId ?? "",
    refusjon?.refusjonskravId ?? "",
    saksFane === "forhandsvarsel" && forhandsvarsel?.status === "SENDT" && !!refusjon
  );
  const {
    sluttrapport,
    error: sluttrapportError,
    isLoading: sluttrapportLaster,
  } = useSluttrapport(sakId ?? "", saksFane === "sluttrapport");
  // Holdes her, fordi fanepanelene avmonteres når de ikke vises.
  const [skjema, setSkjema] = useState<ForelopigVedtakSkjemaTilstand | null>(null);
  const [kvittering, setKvittering] = useState<Kvitteringstilstand | null>(null);
  const [avvistVurderingssending, setAvvistVurderingssending] = useState<{
    sakId: string;
    melding: string;
  } | null>(null);
  const [avsluttSkjema, setAvsluttSkjema] = useState<AvsluttUtenVedtakSkjemaTilstand | null>(null);
  const avsluttUtenVedtak = useAvsluttUtenVedtak(sakId ?? "");

  const startdato = sak?.soknad.behovForBistand.startdato ?? "";
  const returnertVedtak = sak?.oppgavetype === "SOKNAD_RETUR" ? sak.forelopigVedtak : null;
  const foreslattKostnadssted = sak?.foreslattKostnadssted ?? null;
  const oppdaterSkjema: OppdaterSkjema = useCallback(
    (endring) => {
      if (!sakId) return;
      setSkjema((forrige) => {
        const gjeldende =
          forrige?.sakId === sakId
            ? forrige
            : nyttSkjema(
                sakId,
                startdato,
                foreslattKostnadssted,
                returnertVedtak,
                kostnadsstedKanVelges
              );
        const delvis = typeof endring === "function" ? endring(gjeldende) : endring;
        return { ...gjeldende, ...delvis };
      });
    },
    [sakId, startdato, foreslattKostnadssted, returnertVedtak, kostnadsstedKanVelges]
  );

  if (isLoading) return <Loader size="large" title="Laster sak" />;
  if (error || !sak) {
    const forklaring =
      error?.status === 403 && error.kode !== "IKKE_TILGANG"
        ? tilgangAvvistTekst(error, "")
        : undefined;
    const feilId = error?.status === 403 ? feilIdTekst(error) : null;
    return (
      <Box padding="space-24">
        <Alert variant="error">
          <VStack gap="space-8">
            <BodyShort weight="semibold">{feilmelding(error)}</BodyShort>
            {forklaring && <BodyShort>{forklaring}</BodyShort>}
            {feilId && <BodyShort size="small">{feilId}</BodyShort>}
          </VStack>
        </Alert>
      </Box>
    );
  }

  const { soknad } = sak;
  const { ansatt, behovForBistand } = soknad;
  const skjemaTilstand =
    skjema?.sakId === sak.sakId
      ? skjema
      : nyttSkjema(
          sak.sakId,
          behovForBistand.startdato,
          sak.foreslattKostnadssted,
          returnertVedtak,
          kostnadsstedKanVelges
        );
  const visRefusjonKvittering = kvittering?.sakId === sak.sakId && kvittering.type === "refusjon";
  const avsluttKvittering =
    kvittering?.sakId === sak.sakId && kvittering.type === "avslutt-uten-vedtak"
      ? kvittering
      : null;
  const visKvittering =
    kvittering?.sakId === sak.sakId &&
    (visRefusjonKvittering || !!avsluttKvittering || sak.forelopigVedtak !== null);
  // Skjemaet vises bare så lenge saken kan avsluttes, altså ikke etter at en kollega har overtatt.
  const avsluttSkjemaTilstand =
    avsluttSkjema?.sakId === sak.sakId &&
    !sak.avsluttUtenVedtak &&
    (sak.status === "UNDER_BEHANDLING" || sak.status === "TIL_BESLUTNING") &&
    sak.saksbehandlerIdent === innloggetAnsatt?.id
      ? avsluttSkjema
      : null;
  const fane: Fane =
    valgtFane?.sakId === sak.sakId
      ? valgtFane.fane
      : sak.vedtak || sak.oppgavetype === "SOKNAD_RETUR"
        ? "forelopig-vedtak"
        : "vilkarsvurdering";
  const setFane = (nyFane: Fane) => setValgtFane({ sakId: sak.sakId, fane: nyFane });
  const visesSomVedtak = !!sak.vedtak || erBeslutterPåSak(sak, innloggetAnsatt?.id);

  const sendTilBeslutter = async (
    input: NonNullable<ForelopigVedtakSkjemaTilstand["forhandsvisning"]>
  ) => {
    if (
      await forelopigVedtak.sendTilBeslutter(
        input,
        kostnadsstedNavn(kostnadssteder ?? [], input.kostnadssted)
      )
    ) {
      setKvittering({ sakId: sak.sakId, type: "forelopig-vedtak" });
      setSkjema(null);
    }
  };

  const avsluttSakUtenVedtak = async (input: AvsluttUtenVedtakInput) => {
    if (await avsluttUtenVedtak.avslutt(input)) {
      setKvittering({ sakId: sak.sakId, type: "avslutt-uten-vedtak", arsak: input.arsak });
      setAvsluttSkjema(null);
    }
  };

  const godkjenn = async () => {
    if (!sak.forelopigVedtak) return;
    if (await beslutning.fattVedtak(sak.forelopigVedtak.versjon)) {
      setKvittering({ sakId: sak.sakId, type: "vedtak" });
    }
  };

  return (
    <main>
      <Box
        as="section"
        aria-label="Sakens parter"
        background="soft"
        paddingBlock="space-8"
        paddingInline="space-24"
      >
        <HStack gap="space-8" align="center" wrap>
          <HStack className={styles.sakensParter} gap="space-8" align="center">
            <HStack className={styles.part} gap="space-8" align="center">
              <HStack className={styles.partNavn} gap="space-8" align="center" wrap={false}>
                <Buildings2Icon className={styles.partIkon} aria-hidden />
                <BodyShort className={styles.navn} weight="semibold">
                  {soknad.virksomhet.virksomhetsnavn}
                </BodyShort>
                <CopyButton
                  className={styles.kopierknapp}
                  copyText={soknad.virksomhet.virksomhetsnavn}
                  title="Kopier virksomhetsnavn"
                  activeText="Virksomhetsnavnet er kopiert"
                  size="xsmall"
                />
              </HStack>
              <HStack gap="space-8" align="center" wrap={false}>
                <BodyShort aria-hidden>/</BodyShort>
                <BodyShort>
                  {formatOrganisasjonsnummer(soknad.virksomhet.virksomhetsnummer)}
                </BodyShort>
                <CopyButton
                  className={styles.kopierknapp}
                  copyText={soknad.virksomhet.virksomhetsnummer}
                  title="Kopier organisasjonsnummer"
                  activeText="Organisasjonsnummeret er kopiert"
                  size="xsmall"
                />
              </HStack>
            </HStack>
            <HStack className={`${styles.part} ${styles.deltaker}`} gap="space-8" align="center">
              <HStack className={styles.partNavn} gap="space-8" align="center" wrap={false}>
                <FigureOutwardIcon className={styles.partIkon} aria-hidden />
                <Heading className={styles.navn} level="1" size="xsmall">
                  {ansatt.navn}
                </Heading>
                <CopyButton
                  className={styles.kopierknapp}
                  copyText={ansatt.navn}
                  title="Kopier deltakernavn"
                  activeText="Deltakernavnet er kopiert"
                  size="xsmall"
                />
              </HStack>
              <HStack gap="space-8" align="center" wrap={false}>
                <BodyShort aria-hidden>/</BodyShort>
                <BodyShort>{formatFodselsnummer(ansatt.fnr)}</BodyShort>
                <CopyButton
                  className={styles.kopierknapp}
                  copyText={ansatt.fnr}
                  title="Kopier fødselsnummer"
                  activeText="Fødselsnummeret er kopiert"
                  size="xsmall"
                />
              </HStack>
              <AdressebeskyttelseTag
                adressebeskyttelse={sak.adressebeskyttelse}
                size="small"
                variant="outline"
              />
              <EgenAnsattTag skjermet={sak.skjermet} size="small" />
            </HStack>
          </HStack>
          {isLokalBrukerbytteMulig() && !erArenaSak && (
            <Button
              as="a"
              href={arbeidsgiverSoknadUrl(soknad.soknadId)}
              target="_blank"
              rel="noopener noreferrer"
              variant="secondary"
              size="small"
              icon={<ExternalLinkIcon aria-hidden />}
              iconPosition="right"
            >
              Se som arbeidsgiver
            </Button>
          )}
        </HStack>
      </Box>

      <Box
        background="default"
        paddingInline="space-24 space-0"
        borderWidth="0 0 1 0"
        borderColor="neutral-subtle"
      >
        <HStack justify="space-between" align="stretch" gap="space-16" wrap>
          <HStack align="center">
            <Link as={NavLink} to={OVERSIKT_PATH} underline={false}>
              <ArrowLeftIcon aria-hidden />
              <BodyShort as="span" weight="semibold" style={{ overflowWrap: "anywhere" }}>
                Tilbake til liste av saker
              </BodyShort>
            </Link>
          </HStack>
          {!visKvittering && (
            <HStack align="stretch" wrap>
              <Tildeling
                sak={sak}
                onFeil={setTildelingError}
                onAvsluttUtenVedtak={(arsak) => {
                  setAvsluttSkjema(nyttAvsluttUtenVedtakSkjema(sak.sakId, arsak));
                  setSaksFane("soknad");
                }}
              />
              <PanelKnapp
                tekst="Logg"
                ikon={<ClockDashedIcon aria-hidden fontSize="1.5rem" />}
                åpen={sidepanel === "logg"}
                panelId={sidepanelId}
                onClick={() => setSidepanel(sidepanel === "logg" ? null : "logg")}
              />
              {!erArenaSak && (
                <PanelKnapp
                  tekst="Notat"
                  ikon={<NotePencilIcon aria-hidden fontSize="1.5rem" />}
                  åpen={sidepanel === "notat"}
                  panelId={sidepanelId}
                  onClick={() => setSidepanel(sidepanel === "notat" ? null : "notat")}
                  antall={saksnotater.notater?.length}
                  aria-label={`Notat, ${saksnotater.notater?.length ?? 0} notater`}
                />
              )}
            </HStack>
          )}
        </HStack>
        {tildelingError && !visKvittering && (
          <Box paddingBlock="space-8" paddingInline="space-0 space-24">
            <Alert variant="error" size="small">
              {tildelingError.message}
            </Alert>
          </Box>
        )}
      </Box>

      {avsluttKvittering ? (
        <AvsluttUtenVedtakKvittering sak={sak} arsak={avsluttKvittering.arsak} />
      ) : visRefusjonKvittering ? (
        kvittering.utfall === "AVSLAA" ? (
          <Kvitteringsvisning
            tittel="Avslagsvurdering sendt til beslutter"
            tekst="Avslagsvurderingen er sendt til beslutter. Endelig vedtak er ikke fattet."
            rader={[
              { label: "Vurdering", verdi: "Avslå refusjonskrav" },
              { label: "Arbeidsgiver", verdi: sak.soknad.virksomhet.virksomhetsnavn },
              { label: "Deltakere", verdi: sak.soknad.ansatt.navn },
            ]}
          />
        ) : (
          <RefusjonKvittering sak={sak} utfall={kvittering.utfall} />
        )
      ) : visKvittering && sak.forelopigVedtak ? (
        <div>
          {kvittering?.type === "vedtak" ? (
            <VedtakKvittering sak={sak} vedtak={sak.forelopigVedtak} />
          ) : (
            <ForelopigVedtakKvittering sak={sak} vedtak={sak.forelopigVedtak} />
          )}
        </div>
      ) : (
        <Group className={styles.medSidepanel} orientation="horizontal" style={{ height: "auto" }}>
          <Panel id="saksfaner" minSize="320px">
            <Tabs value={saksFane} onChange={(value) => setSaksFane(value as SaksFane)}>
              <Tabs.List aria-label="Saksinnhold">
                <Tabs.Tab value="soknad" label="Søknad" />
                {visSluttrapportFane && <Tabs.Tab value="sluttrapport" label="Sluttrapport" />}
                {visRefusjonFane && <Tabs.Tab value="refusjon" label="Refusjon" />}
                {visForhandsvarselFane && (
                  <Tabs.Tab value="forhandsvarsel" label="Forhåndsvarsel" />
                )}
              </Tabs.List>
              <Tabs.Panel value="soknad">
                <SaksinnholdLayout
                  soknad={soknad}
                  midtreStandardstorrelse="45%"
                  kontroll={
                    avsluttSkjemaTilstand ? (
                      <Box padding="space-16" paddingBlock="space-24 space-32">
                        <AvsluttUtenVedtakSkjema
                          tilstand={avsluttSkjemaTilstand}
                          oppdater={(endring) =>
                            setAvsluttSkjema((forrige) => forrige && { ...forrige, ...endring })
                          }
                          onAvbryt={() => setAvsluttSkjema(null)}
                          onSend={(input) => void avsluttSakUtenVedtak(input)}
                          isSaving={avsluttUtenVedtak.isSaving}
                          error={avsluttUtenVedtak.error}
                        />
                      </Box>
                    ) : sak.avsluttUtenVedtak ? (
                      <Box padding="space-16" paddingBlock="space-24 space-32">
                        <AvsluttUtenVedtakVisning
                          sakId={sak.sakId}
                          avsluttUtenVedtak={sak.avsluttUtenVedtak}
                        />
                      </Box>
                    ) : erArenaSak ? (
                      <Box padding="space-16">
                        <Alert variant="info" size="small">
                          Saken behandles i Arena. Vilkårsvurdering, vedtak og utbetaling gjøres
                          der.
                        </Alert>
                      </Box>
                    ) : (
                      <Tabs value={fane} onChange={(value) => setFane(value as Fane)}>
                        <Tabs.List>
                          <Tabs.Tab value="vilkarsvurdering" label="Vilkårsvurdering" />
                          <Tabs.Tab
                            value="forelopig-vedtak"
                            label={visesSomVedtak ? "Vedtak" : "Foreløpig vedtak"}
                          />
                        </Tabs.List>
                        <Tabs.Panel value="vilkarsvurdering">
                          <VStack
                            gap="space-16"
                            paddingBlock="space-8 space-32"
                            paddingInline="space-8 space-16"
                          >
                            {vilkårLaster ? (
                              <Loader size="medium" title="Laster vilkår" />
                            ) : vilkårError ? (
                              <Alert variant="error" size="small">
                                Kunne ikke hente vilkårene.
                              </Alert>
                            ) : (
                              <Accordion>
                                {vilkår.map((v) => (
                                  <VilkårItem
                                    key={v.id}
                                    vilkår={v}
                                    isSaving={isSaving}
                                    error={lagreError}
                                    onLagre={lagreVurdering}
                                    kanRedigere={kanRedigereVilkår}
                                  />
                                ))}
                              </Accordion>
                            )}
                            <Box paddingInline="space-16">
                              <Link
                                as="button"
                                type="button"
                                className={styles.lenkeknapp}
                                onClick={() => setFane("forelopig-vedtak")}
                              >
                                {visesSomVedtak
                                  ? "Vedtak"
                                  : sak.status === "TIL_BESLUTNING"
                                    ? "Foreløpig vedtak"
                                    : "Fatte foreløpig vedtak"}
                                <ChevronRightIcon aria-hidden />
                              </Link>
                            </Box>
                          </VStack>
                        </Tabs.Panel>
                        <Tabs.Panel value="forelopig-vedtak">
                          <Box padding="space-16" paddingBlock="space-24 space-32">
                            <VStack gap="space-24">
                              {sak.oppgavetype === "SOKNAD_RETUR" && sak.sisteRetur && (
                                <ReturInfoKort retur={sak.sisteRetur} />
                              )}
                              <ForelopigVedtakFane
                                sak={sak}
                                vilkår={vilkår}
                                vilkårLaster={vilkårLaster}
                                vilkårFeilet={!!vilkårError}
                                tilstand={skjemaTilstand}
                                oppdater={oppdaterSkjema}
                                sendTilBeslutter={(input) => void sendTilBeslutter(input)}
                                kostnadssteder={kostnadssteder ?? []}
                                isSaving={forelopigVedtak.isSaving}
                                sendError={forelopigVedtak.error}
                                godkjenn={() => void godkjenn()}
                                beslutning={beslutning}
                              />
                            </VStack>
                          </Box>
                        </Tabs.Panel>
                      </Tabs>
                    )
                  }
                >
                  <Box padding="space-16" paddingBlock="space-32">
                    <VStack gap="space-48">
                      <VStack as="section" gap="space-16">
                        <Heading level="2" size="xsmall">
                          Situasjonen
                        </Heading>
                        <Spørsmål label="Beskriv den ansattes arbeidssituasjon">
                          <BodyLong>{behovForBistand.begrunnelse}</BodyLong>
                        </Spørsmål>
                        <Spørsmål label="Beskriv ansatt sykefravær, og hvilken oppfølging og tilrettelegging dere allerede har tilbudt/prøvd ut?">
                          <BodyLong>{behovForBistand.tilrettelegging}</BodyLong>
                        </Spørsmål>
                      </VStack>

                      <VStack as="section" gap="space-16">
                        <Heading level="2" size="xsmall">
                          Ekspertbistand
                        </Heading>
                        <Spørsmål label="Hva skal eksperten hjelpe dere med?">
                          <BodyLong>{behovForBistand.behov}</BodyLong>
                        </Spørsmål>
                        <Spørsmål label="Hvor mange timer skal eksperten hjelpe dere?">
                          <BodyShort>{behovForBistand.timer} timer</BodyShort>
                        </Spørsmål>
                        <Spørsmål label="Søknadssum">
                          <BodyShort>{formatBeløp(behovForBistand.estimertKostnad)}</BodyShort>
                        </Spørsmål>
                        <Spørsmål label="Startdato">
                          <BodyShort>{formatDate(behovForBistand.startdato)}</BodyShort>
                        </Spørsmål>
                        <Spørsmål label="Sendt inn til Nav">
                          <BodyShort>{formatDate(soknad.innsendtTidspunkt)}</BodyShort>
                        </Spørsmål>
                      </VStack>

                      {/* TODO: fjernes når vedlegg kobles på ekte datakilde */}
                      {isMockEnabled() && (
                        <VStack as="section" gap="space-16">
                          <Heading level="2" size="xsmall">
                            Vedlegg (demo)
                          </Heading>
                          <PdfForhandsvisningListe filer={DEMO_VEDLEGG} />
                        </VStack>
                      )}
                    </VStack>
                  </Box>
                </SaksinnholdLayout>
              </Tabs.Panel>
              {!erArenaSak && (
                <Tabs.Panel value="sluttrapport">
                  <SaksinnholdLayout
                    key={`${sak.sakId}:${
                      sluttrapport && !sluttrapportError ? "med-rapport" : "uten-rapport"
                    }`}
                    soknad={soknad}
                    midtreStandardstorrelse={sluttrapport && !sluttrapportError ? "45%" : "75%"}
                    kontroll={
                      sluttrapport && !sluttrapportError ? (
                        <Sluttrapportkontroll
                          sakId={sak.sakId}
                          sluttrapport={sluttrapport}
                          erTildeltSaksbehandler={
                            !!innloggetAnsatt && sak.saksbehandlerIdent === innloggetAnsatt.id
                          }
                        />
                      ) : undefined
                    }
                  >
                    <SluttrapportVisning
                      key={`${sak.sakId}:${sluttrapport?.opprettet ?? "ingen"}`}
                      sakId={sak.sakId}
                      sluttrapport={sluttrapport}
                      tiltaksperiode={formatPeriode(
                        sak.forelopigVedtak?.tiltaksperiodeFra ?? null,
                        sak.forelopigVedtak?.tiltaksperiodeTil ?? null
                      )}
                      error={sluttrapportError}
                      isLoading={sluttrapportLaster}
                    />
                  </SaksinnholdLayout>
                </Tabs.Panel>
              )}
              {!erArenaSak && (
                <Tabs.Panel value="refusjon">
                  {avvistVurderingssending?.sakId === sak.sakId && (
                    <LocalAlert status="error" role="alert">
                      <LocalAlert.Header>
                        <LocalAlert.Title>
                          Vurderingen ble ikke sendt til beslutter
                        </LocalAlert.Title>
                      </LocalAlert.Header>
                      <LocalAlert.Content>{avvistVurderingssending.melding}</LocalAlert.Content>
                    </LocalAlert>
                  )}
                  <SaksinnholdLayout
                    key={`${sak.sakId}:${refusjon && !refusjonError ? "med-krav" : "uten-krav"}`}
                    soknad={soknad}
                    midtreStandardstorrelse={refusjon && !refusjonError ? "45%" : "75%"}
                    kontroll={
                      refusjon && !refusjonError ? (
                        <Refusjonskontroll
                          key={`${sak.sakId}:${refusjon.refusjonskravId}:${refusjon.status}`}
                          sak={sak}
                          refusjon={refusjon}
                          erTildeltSaksbehandler={
                            !!innloggetAnsatt && sak.saksbehandlerIdent === innloggetAnsatt.id
                          }
                          erInnvilget={sak.status === "INNVILGET"}
                          visAvvistSending={(melding) =>
                            setAvvistVurderingssending(
                              melding ? { sakId: sak.sakId, melding } : null
                            )
                          }
                          onSendt={(utfall) =>
                            setKvittering({ sakId: sak.sakId, type: "refusjon", utfall })
                          }
                        />
                      ) : undefined
                    }
                  >
                    <RefusjonskravVisning
                      key={`${sak.sakId}:${refusjon?.opprettet ?? "ingen"}`}
                      sakId={sak.sakId}
                      refusjon={refusjon}
                      innvilgetBelop={sak.forelopigVedtak?.innvilgetBelop ?? null}
                      tiltaksperiode={formatPeriode(
                        sak.forelopigVedtak?.tiltaksperiodeFra ?? null,
                        sak.forelopigVedtak?.tiltaksperiodeTil ?? null
                      )}
                      orgnr={soknad.virksomhet.virksomhetsnummer}
                      error={refusjonError}
                      isLoading={refusjonLaster}
                    />
                  </SaksinnholdLayout>
                </Tabs.Panel>
              )}
              {visForhandsvarselFane && (
                <Tabs.Panel value="forhandsvarsel">
                  <SaksinnholdLayout soknad={soknad} midtreStandardstorrelse="75%">
                    <ForhandsvarselVisning
                      sakId={sak.sakId}
                      refusjonskravId={refusjon?.refusjonskravId ?? ""}
                      forhandsvarsel={forhandsvarsel}
                      error={forhandsvarselError ?? refusjonError}
                      isLoading={refusjonLaster || forhandsvarselLaster}
                      hentStatusPåNytt={hentForhandsvarselStatusPåNytt}
                      brev={refusjonForhandsvarselBrev}
                    />
                  </SaksinnholdLayout>
                </Tabs.Panel>
              )}
            </Tabs>
          </Panel>
          {visSidepanel && (
            <>
              <KolonneSeparator />
              <Panel
                id="sakssidepanel"
                defaultSize="20rem"
                minSize="260px"
                maxSize="50%"
                groupResizeBehavior="preserve-pixel-size"
              >
                {sidepanel === "logg" ? (
                  <SakSidepanel
                    id={sidepanelId}
                    tittel="Logg"
                    ikon={<ClockDashedIcon aria-hidden />}
                  >
                    <SaksloggInnhold sakId={sak.sakId} />
                  </SakSidepanel>
                ) : (
                  <SakSidepanel
                    id={sidepanelId}
                    tittel="Notater"
                    ikon={<NotePencilIcon aria-hidden />}
                  >
                    <Saksnotater
                      sakId={sak.sakId}
                      notater={saksnotater.notater}
                      error={saksnotater.error}
                      isLoading={saksnotater.isLoading}
                    />
                  </SakSidepanel>
                )}
              </Panel>
            </>
          )}
        </Group>
      )}
    </main>
  );
}

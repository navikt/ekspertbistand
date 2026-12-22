import { http, bypass, HttpResponse } from "msw";
import type { ForelopigVedtakInput } from "../hooks/useForelopigVedtak";
import type { ForelopigVedtakOppsett, Kostnadssted } from "../hooks/useForelopigVedtakOppsett";
import type { Kommune } from "../hooks/useSaksfilter";
import type { SluttrapportStatusDto, SluttrapportVurderingInput } from "../hooks/useSluttrapport";
import {
  refusjonBeskjed,
  REFUSJON_ÅRSAKSREKKEFØLGE,
  MAKS_BEGRUNNELSE_REFUSJON,
  type RefusjonStatusDto,
  type Refusjonsforhandsvarsel,
  type Refusjonsutfall,
} from "../hooks/useRefusjon";
import type { Mottaker } from "../hooks/useVedtaksbrev";
import type {
  AvsluttUtenVedtak,
  ForelopigUtfall,
  ForelopigVedtak,
  Retur,
  ReturArsak,
  SakDetaljer,
  Vedtak,
} from "../hooks/useSak";
import {
  type Oppgavetype,
  type SakInfo,
  type SakListeElement,
  type Saksstatus,
  type SoknadStatus,
  type Virksomhetstype,
  rolleForOppgave,
} from "../hooks/useSaker";
import { virksomhetstypeVisning } from "../hooks/useVirksomhetstypefilter";
import {
  AUTOMATISK_OPPFYLTE_VILKAR,
  VILKAR_TEKSTER,
  type VilkarId,
  type VilkarsvurderingDTO,
} from "../hooks/useVilkår";
import type { SaksloggInnslag, SaksloggResponse } from "../hooks/useSakslogg";
import type { Saksnotat, SaksnotaterResponse } from "../hooks/useSaksnotater";
import { mockInnloggetAnsatt } from "../mock/ansatt";
import { tolkSoknadssum } from "../utils/belop";
import {
  SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_BREV_URL,
  SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_FORHANDSVISNING_URL,
  SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_URL,
  SAKSBEHANDLING_FORELOPIG_VEDTAK_BREV_URL,
  SAKSBEHANDLING_SAKSFILTER_URL,
  SAKSBEHANDLING_FORELOPIG_VEDTAK_FORHANDSVISNING_URL,
  SAKSBEHANDLING_FORELOPIG_VEDTAK_OPPSETT_URL,
  SAKSBEHANDLING_KONTONUMMER_URL,
  SAKSBEHANDLING_REFUSJON_BESLUTTER_TILDELING_URL,
  SAKSBEHANDLING_REFUSJON_FORELOPIG_VURDERING_URL,
  SAKSBEHANDLING_REFUSJON_FORHANDSVISNING_URL,
  SAKSBEHANDLING_REFUSJON_KONTROLLERT_URL,
  SAKSBEHANDLING_REFUSJON_RETUR_URL,
  SAKSBEHANDLING_REFUSJON_URL,
  SAKSBEHANDLING_REFUSJON_VEDTAK_URL,
  SAKSBEHANDLING_REFUSJON_VURDERING_URL,
  SAKSBEHANDLING_REFUSJON_VEDLEGG_URL,
  SAKSBEHANDLING_REFUSJON_VURDERINGSBREV_URL,
  SAKSBEHANDLING_RETUR_URL,
  SAKSBEHANDLING_SAKER_URL,
  SAKSBEHANDLING_SAKSNOTATER_URL,
  SAKSBEHANDLING_SAKSNOTAT_URL,
  SAKSBEHANDLING_SLUTTRAPPORT_FIL_URL,
  SAKSBEHANDLING_SLUTTRAPPORT_URL,
  SAKSBEHANDLING_SLUTTRAPPORT_VURDERING_URL,
  SAKSBEHANDLING_VEDTAK_URL,
  SESSION_URL,
} from "../utils/constants";
import { gjeldendeMaksSats } from "../utils/maksSats";

const innslag = (
  id: string,
  tidspunkt: string,
  utfortAvRolle: SaksloggInnslag["utfortAvRolle"],
  utfortAvNavn: string,
  notat: string
): SaksloggInnslag => ({
  id,
  tidspunkt,
  utfortAvRolle,
  utfortAvIdent: utfortAvRolle === "SYSTEM" ? null : "Z999999",
  utfortAvNavn,
  notat,
});

const mockSakslogg: SaksloggInnslag[] = [
  innslag(
    "9",
    "2026-06-17T07:01:00Z",
    "SAKSBEHANDLER",
    "Mina Minnloo",
    "Refusjonskrav sendt til utbetaling"
  ),
  innslag(
    "8",
    "2026-06-17T06:34:00Z",
    "SAKSBEHANDLER",
    "Mina Minnloo",
    "Sluttrapport er registrert som mottatt"
  ),
  innslag(
    "7",
    "2026-06-14T08:41:00Z",
    "SYSTEM",
    "System",
    "Refusjonskrav mottatt fra arbeidsgiver"
  ),
  innslag("6", "2026-06-14T08:32:00Z", "SYSTEM", "System", "Sluttrapport mottatt fra arbeidsgiver"),
  innslag(
    "5",
    "2026-04-06T12:15:00Z",
    "BESLUTTER",
    "Bea Beslutter",
    "Vedtak fattet: Søknad innvilget (22 000 kr)"
  ),
  innslag("4", "2026-04-06T07:45:00Z", "BESLUTTER", "Bea Beslutter", "Sak tildelt"),
  innslag(
    "3",
    "2026-04-05T07:32:00Z",
    "SAKSBEHANDLER",
    "Sara Saksbehandler",
    "Vurdering: Innvilge"
  ),
  innslag("2", "2026-04-02T06:00:00Z", "SAKSBEHANDLER", "Sara Saksbehandler", "Sak tildelt"),
  innslag(
    "1",
    "2026-03-30T10:00:00Z",
    "SYSTEM",
    "System",
    "Søknad mottatt fra arbeidsgiver (Bygg og Anlegg AS)"
  ),
];

const kollega = { ident: "H654321", navn: "Hedda Hansen" };
const mockBeslutter = { ident: "B123456", navn: "Bea Beslutter" };

const mockRoller = { saksbehandler: true, beslutter: true };

const mockSaksnotater = new Map<string, Saksnotat[]>([
  [
    "9c2f7a10-0000-4000-8000-000000002002",
    [
      {
        notatId: "4b1d0c3e-0000-4000-8000-000000000002",
        tekst:
          "Ringte arbeidsgiver. De sender oppdatert kostnadsoverslag fra eksperten i løpet av uka.",
        skrevetAvIdent: mockInnloggetAnsatt.id,
        skrevetAvNavn: mockInnloggetAnsatt.navn,
        skrevetAvRolle: "SAKSBEHANDLER",
        opprettet: "2026-04-03T09:42:00Z",
        endret: null,
      },
      {
        notatId: "4b1d0c3e-0000-4000-8000-000000000001",
        tekst: "Sjekk at timeprisen er i tråd med satsen før vedtak.",
        skrevetAvIdent: mockBeslutter.ident,
        skrevetAvNavn: mockBeslutter.navn,
        skrevetAvRolle: "BESLUTTER",
        opprettet: "2026-04-02T12:15:00Z",
        endret: null,
      },
    ],
  ],
]);

type DeltakerAvvisning =
  | "AVVIST_SKJERMING"
  | "AVVIST_FORTROLIG_ADRESSE"
  | "AVVIST_STRENGT_FORTROLIG_ADRESSE"
  | "IKKE_TILGANG";

type Innsendingsoppgave = {
  oppgavetype: "REFUSJON" | "REFUSJON_RETUR" | "REFUSJON_BESLUTTER" | "SLUTTRAPPORT";
  mottatt: string;
};

type MockSak = Pick<SakInfo, "sakId" | "status" | "saksbehandlerIdent" | "saksbehandlerNavn"> &
  Partial<SakInfo> & {
    innsendingsoppgaver?: Innsendingsoppgave[];
    /** Uten verdi får saken en kommune i Agder ut fra rekkefølgen, eller ingen. */
    kommunenummer?: string | null;
    skjermet?: boolean;
    /** Svaret fra Tilgangsmaskinen for den innloggede, slik backend sender det videre. */
    deltakerAvvist?: DeltakerAvvisning;
    soknad: {
      soknadId: string;
      virksomhetsnavn: string;
      ansattNavn: string;
      innsendtTidspunkt: string;
      startdato: string;
      status?: SoknadStatus;
      estimertKostnad?: string;
    };
  };

const mockSaker: MockSak[] = [
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002001",
    status: "OPPRETTET",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001001",
      virksomhetsnavn: "Lomma kommune Måsen omsorgsbolig",
      ansattNavn: "Mona Moonlight",
      innsendtTidspunkt: "2026-10-30T09:12:00Z",
      startdato: "2026-11-22",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002002",
    status: "UNDER_BEHANDLING",
    saksbehandlerIdent: mockInnloggetAnsatt.id,
    saksbehandlerNavn: mockInnloggetAnsatt.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001002",
      virksomhetsnavn: "Hallandsbro hotell AS",
      ansattNavn: "Mari Currire",
      innsendtTidspunkt: "2026-10-28T13:40:00Z",
      startdato: "2026-11-15",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002003",
    status: "TIL_BESLUTNING",
    saksbehandlerIdent: mockInnloggetAnsatt.id,
    saksbehandlerNavn: mockInnloggetAnsatt.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001003",
      virksomhetsnavn: "Mega Sales Dyypvik",
      ansattNavn: "Erik Leverholdt",
      innsendtTidspunkt: "2026-10-27T08:05:00Z",
      startdato: "2026-11-10",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002004",
    status: "UNDER_BEHANDLING",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    behandlendeEnhet: "0301",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001004",
      virksomhetsnavn: "Bygg og Fix AS",
      ansattNavn: "Jon Larson",
      innsendtTidspunkt: "2026-10-25T11:30:00Z",
      startdato: "2026-11-01",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002005",
    status: "OPPRETTET",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001005",
      virksomhetsnavn: "Solbakken barnehage",
      ansattNavn: "Viktor Wilhelmsson",
      innsendtTidspunkt: "2026-10-24T07:55:00Z",
      startdato: "2026-11-05",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002006",
    status: "INNVILGET",
    innsendingsoppgaver: [
      { oppgavetype: "REFUSJON", mottatt: "2026-11-09T14:15:00Z" },
      { oppgavetype: "SLUTTRAPPORT", mottatt: "2026-11-08T10:30:00Z" },
    ],
    saksbehandlerIdent: "O111222",
    saksbehandlerNavn: "Ola Oppdiktet",
    beslutterIdent: mockBeslutter.ident,
    beslutterNavn: mockBeslutter.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001006",
      virksomhetsnavn: "Flisfiksern AS",
      ansattNavn: "Dorotea Danielssen",
      innsendtTidspunkt: "2026-09-12T10:00:00Z",
      startdato: "2026-10-01",
      status: "godkjent",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002007",
    status: "AVSLATT",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    beslutterIdent: mockBeslutter.ident,
    beslutterNavn: mockBeslutter.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001007",
      virksomhetsnavn: "Ortopedisk avdeling",
      ansattNavn: "Hanna Sødervik",
      innsendtTidspunkt: "2026-09-08T14:20:00Z",
      startdato: "2026-09-20",
      status: "avslatt",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002008",
    status: "AVSLUTTET",
    kildeTilBehandling: "ARENA",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    arenaSakId: "2026123456",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001008",
      virksomhetsnavn: "Solbro swømlag",
      ansattNavn: "Mons Malmberg",
      innsendtTidspunkt: "2026-08-30T09:00:00Z",
      startdato: "2026-09-15",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002009",
    status: "UNDER_BEHANDLING",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001009",
      virksomhetsnavn: "Fjordkanten regnskap AS",
      ansattNavn: "Petra Pålsrud",
      innsendtTidspunkt: "2026-10-20T08:15:00Z",
      startdato: "2026-11-03",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002010",
    status: "UNDER_BEHANDLING",
    saksbehandlerIdent: mockInnloggetAnsatt.id,
    saksbehandlerNavn: mockInnloggetAnsatt.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001010",
      virksomhetsnavn: "Nordlys transport AS",
      ansattNavn: "Kari Kalkun",
      innsendtTidspunkt: "2026-10-29T10:45:00Z",
      startdato: "2026-11-22",
      estimertKostnad: "30000",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002011",
    status: "OPPRETTET",
    kildeTilBehandling: "ARENA",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    arenaSakId: "2026654321",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001011",
      virksomhetsnavn: "Elvebredden snekkerverksted",
      ansattNavn: "Trond Trestamme",
      innsendtTidspunkt: "2026-10-18T12:00:00Z",
      startdato: "2026-11-08",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002012",
    status: "TIL_BESLUTNING",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001012",
      virksomhetsnavn: "Partner & Billingstad AS",
      ansattNavn: "Anna Lena Hjalmarsson",
      innsendtTidspunkt: "2026-10-16T09:20:00Z",
      startdato: "2026-11-12",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002013",
    status: "TIL_BESLUTNING",
    behandlendeEnhet: "4711",
    kommunenummer: "1103",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    beslutterIdent: mockBeslutter.ident,
    beslutterNavn: mockBeslutter.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001013",
      virksomhetsnavn: "Hønbro flytthjelp",
      ansattNavn: "Sofie Segerhård",
      innsendtTidspunkt: "2026-10-14T13:05:00Z",
      startdato: "2026-11-18",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002014",
    status: "TIL_BESLUTNING",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    beslutterIdent: mockInnloggetAnsatt.id,
    beslutterNavn: mockInnloggetAnsatt.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001014",
      virksomhetsnavn: "Lillestrøm lydstudio",
      ansattNavn: "Mats Mikrofon",
      innsendtTidspunkt: "2026-10-13T10:15:00Z",
      startdato: "2026-11-20",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002015",
    status: "UNDER_BEHANDLING",
    kildeTilBehandling: "ARENA",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    arenaSakId: "2026777888",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001015",
      virksomhetsnavn: "Strandvik bakeri",
      ansattNavn: "Bente Brødskive",
      innsendtTidspunkt: "2026-10-11T08:30:00Z",
      startdato: "2026-11-10",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002016",
    status: "UNDER_BEHANDLING",
    kildeTilBehandling: "ARENA",
    saksbehandlerIdent: mockInnloggetAnsatt.id,
    saksbehandlerNavn: mockInnloggetAnsatt.navn,
    arenaSakId: "2026999000",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001016",
      virksomhetsnavn: "Havbris kafé",
      ansattNavn: "Ola Oppskrift",
      innsendtTidspunkt: "2026-10-09T11:45:00Z",
      startdato: "2026-11-05",
    },
  },
  {
    // Mock-brukeren sendte det foreløpige vedtaket etter retur og står fortsatt som beslutter.
    sakId: "9c2f7a10-0000-4000-8000-000000002017",
    status: "TIL_BESLUTNING",
    saksbehandlerIdent: mockInnloggetAnsatt.id,
    saksbehandlerNavn: mockInnloggetAnsatt.navn,
    beslutterIdent: mockInnloggetAnsatt.id,
    beslutterNavn: mockInnloggetAnsatt.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001017",
      virksomhetsnavn: "Fjordglimt hotell",
      ansattNavn: "Ivar Inhabil",
      innsendtTidspunkt: "2026-10-12T09:00:00Z",
      startdato: "2026-11-15",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002018",
    status: "UNDER_BEHANDLING",
    saksbehandlerIdent: mockInnloggetAnsatt.id,
    saksbehandlerNavn: mockInnloggetAnsatt.navn,
    beslutterIdent: mockBeslutter.ident,
    beslutterNavn: mockBeslutter.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001018",
      virksomhetsnavn: "Returvik regnskap",
      ansattNavn: "Rita Retur",
      innsendtTidspunkt: "2026-10-10T08:00:00Z",
      startdato: "2026-11-12",
      estimertKostnad: "20000",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002023",
    status: "OPPRETTET",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    adressebeskyttelse: "STRENGT_FORTROLIG",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001023",
      virksomhetsnavn: "Skjermet verksted",
      ansattNavn: "Sigrid Strengt",
      innsendtTidspunkt: "2026-10-30T08:00:00Z",
      startdato: "2026-12-02",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002024",
    status: "OPPRETTET",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    adressebeskyttelse: "FORTROLIG",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001024",
      virksomhetsnavn: "Lukket lager",
      ansattNavn: "Frode Fortrolig",
      innsendtTidspunkt: "2026-10-30T07:00:00Z",
      startdato: "2026-12-04",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002019",
    status: "OPPRETTET",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    skjermet: true,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001019",
      virksomhetsnavn: "Nav arbeidslivssenter Vestland",
      ansattNavn: "Synne Skjermet",
      innsendtTidspunkt: "2026-10-29T08:30:00Z",
      startdato: "2026-12-01",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002020",
    status: "OPPRETTET",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    skjermet: true,
    deltakerAvvist: "AVVIST_SKJERMING",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001020",
      virksomhetsnavn: "Nav Bergenhus",
      ansattNavn: "Even Egenansatt",
      innsendtTidspunkt: "2026-10-28T13:15:00Z",
      startdato: "2026-12-03",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002021",
    status: "OPPRETTET",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    deltakerAvvist: "AVVIST_STRENGT_FORTROLIG_ADRESSE",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001021",
      virksomhetsnavn: "Skjult bakeri",
      ansattNavn: "Kari Kode",
      innsendtTidspunkt: "2026-10-27T10:00:00Z",
      startdato: "2026-12-05",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002022",
    status: "OPPRETTET",
    saksbehandlerIdent: null,
    saksbehandlerNavn: null,
    deltakerAvvist: "AVVIST_FORTROLIG_ADRESSE",
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001022",
      virksomhetsnavn: "Skjult snekkeri",
      ansattNavn: "Frida Fortrolig",
      innsendtTidspunkt: "2026-10-26T09:00:00Z",
      startdato: "2026-12-07",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002025",
    status: "SOKNAD_TRUKKET",
    saksbehandlerIdent: mockInnloggetAnsatt.id,
    saksbehandlerNavn: mockInnloggetAnsatt.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001025",
      virksomhetsnavn: "Fjordbris kafé",
      ansattNavn: "Tora Tilbaketrekk",
      innsendtTidspunkt: "2026-10-20T10:00:00Z",
      startdato: "2026-11-25",
      status: "trukket",
    },
  },
  {
    sakId: "9c2f7a10-0000-4000-8000-000000002026",
    status: "SOKNAD_AVVIST",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001026",
      virksomhetsnavn: "Nordlys regnskap AS",
      ansattNavn: "Aksel Avvik",
      innsendtTidspunkt: "2026-10-19T12:30:00Z",
      startdato: "2026-11-28",
      status: "avvist",
    },
  },
];

const mockVurderingRefusjonSakId = "9c2f7a10-0000-4000-8000-000000002030";
mockSaker.push({
  sakId: mockVurderingRefusjonSakId,
  status: "INNVILGET",
  saksbehandlerIdent: mockInnloggetAnsatt.id,
  saksbehandlerNavn: mockInnloggetAnsatt.navn,
  innsendingsoppgaver: [
    { oppgavetype: "SLUTTRAPPORT", mottatt: "2026-10-30T12:30:00Z" },
    { oppgavetype: "REFUSJON", mottatt: "2026-10-30T13:25:00Z" },
  ],
  soknad: {
    soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001030",
    status: "godkjent",
    virksomhetsnavn: "Eksempel transport AS",
    ansattNavn: "Testperson",
    innsendtTidspunkt: "2026-10-29T10:45:00Z",
    startdato: "2026-11-22",
    estimertKostnad: "24000",
  },
});

const mockRefusjonTilBeslutningSakId = "9c2f7a10-0000-4000-8000-000000002031";
const mockRefusjonGodkjentSakId = "9c2f7a10-0000-4000-8000-000000002032";
const mockRefusjonKlarSakId = "9c2f7a10-0000-4000-8000-000000002033";
mockSaker.push(
  {
    sakId: mockRefusjonTilBeslutningSakId,
    status: "INNVILGET",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    innsendingsoppgaver: [{ oppgavetype: "REFUSJON_BESLUTTER", mottatt: "2026-10-31T09:10:00Z" }],
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001031",
      status: "godkjent",
      virksomhetsnavn: "Fjordkraft verksted AS",
      ansattNavn: "Petter Refusjon",
      innsendtTidspunkt: "2026-10-20T08:15:00Z",
      startdato: "2026-11-01",
      estimertKostnad: "24000",
    },
  },
  {
    sakId: mockRefusjonGodkjentSakId,
    status: "INNVILGET",
    saksbehandlerIdent: kollega.ident,
    saksbehandlerNavn: kollega.navn,
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001032",
      status: "godkjent",
      virksomhetsnavn: "Sørlandet rør AS",
      ansattNavn: "Gunn Godkjent",
      innsendtTidspunkt: "2026-10-18T11:00:00Z",
      startdato: "2026-10-25",
      estimertKostnad: "24000",
    },
  },
  {
    sakId: mockRefusjonKlarSakId,
    status: "INNVILGET",
    saksbehandlerIdent: mockInnloggetAnsatt.id,
    saksbehandlerNavn: mockInnloggetAnsatt.navn,
    innsendingsoppgaver: [{ oppgavetype: "REFUSJON", mottatt: "2026-10-31T10:40:00Z" }],
    soknad: {
      soknadId: "5b1e0d3c-1f4a-4c1e-9a51-000000001033",
      status: "godkjent",
      virksomhetsnavn: "Agder sveis AS",
      ansattNavn: "Kari Klar",
      innsendtTidspunkt: "2026-10-21T13:30:00Z",
      startdato: "2026-11-03",
      estimertKostnad: "24000",
    },
  }
);

const MOCK_MAKS_SATSER = [{ gyldigFra: "2026-01-01", belop: 24000 }];

// Samme rekkefølge som `KOSTNADSSTEDER` i backend.
const MOCK_KOSTNADSSTEDER: Kostnadssted[] = [
  { enhetsnummer: "0291", navn: "Nav arbeidslivssenter Øst-Viken" },
  { enhetsnummer: "0391", navn: "Nav arbeidslivssenter Oslo" },
  { enhetsnummer: "0491", navn: "Nav arbeidslivssenter Innlandet" },
  { enhetsnummer: "0691", navn: "Nav arbeidslivssenter Vest-Viken" },
  { enhetsnummer: "0891", navn: "Nav arbeid og helse Vestfold og Telemark" },
  { enhetsnummer: "1091", navn: "Nav arbeidslivssenter Agder" },
  { enhetsnummer: "1191", navn: "Nav arbeidslivssenter Rogaland" },
  { enhetsnummer: "1291", navn: "Nav arbeidslivssenter Vestland" },
  { enhetsnummer: "1591", navn: "Nav arbeidslivssenter Møre og Romsdal" },
  { enhetsnummer: "1891", navn: "Nav arbeidslivssenter Nordland" },
  { enhetsnummer: "1991", navn: "Nav arbeidslivssenter Troms og Finnmark" },
  { enhetsnummer: "5772", navn: "Nav arbeidslivssenter Trøndelag" },
];

const finnKostnadssted = (enhetsnummer: unknown) =>
  MOCK_KOSTNADSSTEDER.find((k) => k.enhetsnummer === enhetsnummer);

const mockKostnadssted = (enhetsnummer: string) => ({
  kostnadssted: enhetsnummer,
  kostnadsstedNavn: finnKostnadssted(enhetsnummer)?.navn ?? null,
});

const UTEN_KOSTNADSSTED = { kostnadssted: null, kostnadsstedNavn: null };

// Backend slår opp enheten uten adressebeskyttelse for 2103. Mockens 4710 står ikke på lista, så den låner 1291.
const MOCK_FORSLAG: Record<string, string> = { "2103": "0391", "4710": "1291" };

const foreslattKostnadssted = (behandlendeEnhet: string | null) => {
  if (!behandlendeEnhet) return null;
  const forslag = MOCK_FORSLAG[behandlendeEnhet] ?? behandlendeEnhet;
  return finnKostnadssted(forslag) ? forslag : null;
};

// Ordrett som `forelopig_vedtak.json` i backend.
const mockOppsett: ForelopigVedtakOppsett = {
  standardtekster: {
    INNVILGE_REDUSERT: {
      arbeidsgiver:
        "Dere søkte om {soknadssum} kr, Nav har innvilget {innvilgetBelop} kr i tilskudd til ekspertbistand.",
    },
  },
  maksSatser: MOCK_MAKS_SATSER,
  kostnadssteder: MOCK_KOSTNADSSTEDER,
  kostnadsstedKanVelges: false,
};

const forelopigVedtakStore = new Map<string, ForelopigVedtak>([
  [
    "9c2f7a10-0000-4000-8000-000000002003",
    {
      versjon: 1,
      utfall: "INNVILGE_REDUSERT",
      innvilgetBelop: 17000,
      tiltaksperiodeFra: "2026-11-10",
      tiltaksperiodeTil: "2026-12-31",
      begrunnelseDeltaker:
        "Dere søkte om 22 000 kr, Nav har innvilget 17 000 kr i tilskudd til ekspertbistand.",
      begrunnelseArbeidsgiver:
        "Dere søkte om 22 000 kr, Nav har innvilget 17 000 kr i tilskudd til ekspertbistand.",
      ...mockKostnadssted("1091"),
      innstiltAvIdent: mockInnloggetAnsatt.id,
      sendtTidspunkt: "2026-10-31T09:30:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002012",
    {
      versjon: 1,
      utfall: "INNVILGE",
      innvilgetBelop: 22000,
      tiltaksperiodeFra: "2026-11-12",
      tiltaksperiodeTil: "2026-12-15",
      begrunnelseDeltaker: "Arbeidsgiveren din har fått tilskudd til ekspertbistand.",
      begrunnelseArbeidsgiver: null,
      ...mockKostnadssted("0491"),
      innstiltAvIdent: kollega.ident,
      sendtTidspunkt: "2026-10-30T12:00:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002013",
    {
      versjon: 1,
      utfall: "AVSLAA",
      innvilgetBelop: null,
      tiltaksperiodeFra: null,
      tiltaksperiodeTil: null,
      begrunnelseDeltaker: "Søknaden oppfyller ikke vilkårene for tilskudd.",
      begrunnelseArbeidsgiver: "Søknaden oppfyller ikke vilkårene for tilskudd.",
      ...UTEN_KOSTNADSSTED,
      innstiltAvIdent: kollega.ident,
      sendtTidspunkt: "2026-10-29T08:00:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002014",
    {
      versjon: 1,
      utfall: "INNVILGE",
      innvilgetBelop: 18000,
      tiltaksperiodeFra: "2026-11-20",
      tiltaksperiodeTil: "2026-12-20",
      begrunnelseDeltaker: "Arbeidsgiveren din har fått tilskudd til ekspertbistand.",
      begrunnelseArbeidsgiver: null,
      ...mockKostnadssted("1091"),
      innstiltAvIdent: kollega.ident,
      sendtTidspunkt: "2026-10-28T14:00:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002006",
    {
      versjon: 1,
      utfall: "INNVILGE",
      innvilgetBelop: 22000,
      tiltaksperiodeFra: "2026-10-01",
      tiltaksperiodeTil: "2026-12-31",
      begrunnelseDeltaker: "Arbeidsgiveren din har fått tilskudd til ekspertbistand.",
      begrunnelseArbeidsgiver: null,
      ...mockKostnadssted("1191"),
      innstiltAvIdent: "O111222",
      sendtTidspunkt: "2026-09-18T10:00:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002007",
    {
      versjon: 1,
      utfall: "AVSLAA",
      innvilgetBelop: null,
      tiltaksperiodeFra: null,
      tiltaksperiodeTil: null,
      begrunnelseDeltaker: "Søknaden oppfyller ikke vilkårene for tilskudd.",
      begrunnelseArbeidsgiver: "Søknaden oppfyller ikke vilkårene for tilskudd.",
      ...UTEN_KOSTNADSSTED,
      innstiltAvIdent: kollega.ident,
      sendtTidspunkt: "2026-09-14T09:00:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002017",
    {
      versjon: 2,
      utfall: "INNVILGE",
      innvilgetBelop: 22000,
      tiltaksperiodeFra: "2026-11-15",
      tiltaksperiodeTil: "2026-12-15",
      begrunnelseDeltaker: "Arbeidsgiveren din har fått tilskudd til ekspertbistand.",
      begrunnelseArbeidsgiver: null,
      ...mockKostnadssted("1091"),
      innstiltAvIdent: mockInnloggetAnsatt.id,
      sendtTidspunkt: "2026-10-27T11:00:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002018",
    {
      versjon: 1,
      utfall: "INNVILGE_REDUSERT",
      innvilgetBelop: 15000,
      tiltaksperiodeFra: "2026-11-12",
      tiltaksperiodeTil: "2026-12-12",
      begrunnelseDeltaker: "Arbeidsgiveren din har fått tilskudd til ekspertbistand.",
      begrunnelseArbeidsgiver:
        "Dere søkte om 20 000 kr, Nav har innvilget 15 000 kr i tilskudd til ekspertbistand.",
      ...mockKostnadssted("0491"),
      innstiltAvIdent: mockInnloggetAnsatt.id,
      sendtTidspunkt: "2026-10-26T13:00:00Z",
    },
  ],
]);

const returStore = new Map<string, Retur>([
  [
    "9c2f7a10-0000-4000-8000-000000002018",
    {
      forelopigVedtakVersjon: 1,
      aarsaker: ["FEIL_FAKTA", "ANNET"],
      forklaring:
        "Tiltaksperioden stemmer ikke med søknaden. Sjekk startdato og beløp med arbeidsgiver.",
      returnertAvNavn: mockBeslutter.navn,
      tidspunkt: "2026-10-27T08:30:00Z",
    },
  ],
]);

const vedtakStore = new Map<string, Vedtak>([
  [
    "9c2f7a10-0000-4000-8000-000000002006",
    {
      utfall: "INNVILGET",
      forelopigVedtakVersjon: 1,
      fattetAvNavn: mockBeslutter.navn,
      fattetTidspunkt: "2026-09-19T12:00:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002007",
    {
      utfall: "AVSLATT",
      forelopigVedtakVersjon: 1,
      fattetAvNavn: mockBeslutter.navn,
      fattetTidspunkt: "2026-09-15T12:00:00Z",
    },
  ],
]);

const avsluttUtenVedtakStore = new Map<string, AvsluttUtenVedtak>([
  [
    "9c2f7a10-0000-4000-8000-000000002025",
    {
      arsak: "SOKNAD_TRUKKET",
      tekstDeltaker:
        "Arbeidsgiveren din har gitt beskjed om at dere ikke lenger trenger ekspertbistand.",
      tekstArbeidsgiver: "Dere ga oss beskjed på telefon om at dere trekker søknaden.",
      avsluttetAvNavn: mockInnloggetAnsatt.navn,
      tidspunkt: "2026-10-22T09:15:00Z",
    },
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002026",
    {
      arsak: "SOKNAD_AVVIST",
      tekstDeltaker: "Søknaden gjelder ikke en arbeidstaker hos virksomheten.",
      tekstArbeidsgiver:
        "Deltakeren er ikke ansatt hos dere, og søknaden skulle ikke vært sendt inn.",
      avsluttetAvNavn: kollega.navn,
      tidspunkt: "2026-10-21T13:45:00Z",
    },
  ],
]);

// Speiler tildelingHindring i backend: bare saker som venter på saksbehandler.
// Speiler `tildelingHindring` i SakApi.kt: saken må ha en oppgave for saksbehandler.
const kanTildeles = (sak: Pick<SakInfo, "oppgavetype" | "saksbehandlerIdent">) =>
  rolleForOppgave(sak.oppgavetype) === "saksbehandler" &&
  sak.saksbehandlerIdent !== mockInnloggetAnsatt.id;

const mockRefusjonSakId = "9c2f7a10-0000-4000-8000-000000002010";
// Saker med refusjonskrav og sluttrapport som følger dokumentstatus, ikke oppgavene.
const mockDokumentSaker = new Set([
  mockRefusjonSakId,
  mockVurderingRefusjonSakId,
  mockRefusjonTilBeslutningSakId,
  mockRefusjonGodkjentSakId,
  mockRefusjonKlarSakId,
]);
// Dokumenthistorikken beholdes selv om vurdering fjerner den aktive oppgaven.
const mockInnsendingstyper = new Map(
  mockSaker.map((sak) => [
    sak.sakId,
    new Set(sak.innsendingsoppgaver?.map((oppgave) => oppgave.oppgavetype)),
  ])
);
const mockInnsendinger = (sakId: string): SakDetaljer["innsendinger"] => {
  if (mockDokumentSaker.has(sakId)) {
    const { refusjon: mockRefusjon, sluttrapport: mockSluttrapport } = mockDokumenter(sakId);
    return {
      refusjonskrav: mockRefusjon.status === "MOTTATT" ? mockRefusjon.opprettet : null,
      sluttrapport: mockSluttrapport.status === "MOTTATT" ? mockSluttrapport.opprettet : null,
    };
  }
  const oppgaver = mockSaker.find((s) => s.sakId === sakId)?.innsendingsoppgaver ?? [];
  const mottatt = (type: Innsendingsoppgave["oppgavetype"]) =>
    oppgaver.find((oppgave) => oppgave.oppgavetype === type)?.mottatt ?? null;
  return {
    refusjonskrav: mottatt("REFUSJON") ?? mottatt("REFUSJON_RETUR"),
    sluttrapport: mottatt("SLUTTRAPPORT"),
  };
};
const harMockInnsending = (sakId: string, type: "REFUSJON" | "SLUTTRAPPORT") => {
  if (mockDokumentSaker.has(sakId)) return true;
  return mockInnsendingstyper.get(sakId)?.has(type) ?? false;
};
const mockRefusjonsvedleggId = "b7fa1e19-6adc-4444-b592-1567343686f6";
const mockPdfBytes = (() => {
  const objekter = [
    "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
    "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
    "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << >> >>\nendobj\n",
  ];
  let pdf = "%PDF-1.4\n";
  const offsetter = [0];
  for (const objekt of objekter) {
    offsetter.push(pdf.length);
    pdf += objekt;
  }
  const xrefStart = pdf.length;
  pdf += `xref\n0 ${offsetter.length}\n0000000000 65535 f \n`;
  pdf += offsetter
    .slice(1)
    .map((offset) => `${String(offset).padStart(10, "0")} 00000 n \n`)
    .join("");
  pdf += `trailer\n<< /Size ${offsetter.length} /Root 1 0 R >>\nstartxref\n${xrefStart}\n%%EOF\n`;
  return new TextEncoder().encode(pdf);
})();
const mockRefusjonMal: RefusjonStatusDto = {
  refusjonskravId: "c7fa1e19-6adc-4444-b592-1567343686f6",
  status: "MOTTATT",
  arsaker: [],
  begrunnelse: null,
  vurdertAvIdent: null,
  vurdertAvNavn: null,
  vurdertTidspunkt: null,
  belopKroner: 18400,
  kontonummer: "12300422230",
  innvilgetBelopKroner: 24000,
  beslutterIdent: null,
  beslutterNavn: null,
  kanTildeleMegSomBeslutter: false,
  forelopigVurdering: null,
  sisteRetur: null,
  vedtak: null,
  opprettet: "2026-10-30T13:25:00Z",
  vedlegg: [
    {
      id: mockRefusjonsvedleggId,
      filnavn: "kvittering-arbeidsterapeut.pdf",
      storrelse: mockPdfBytes.length,
    },
  ],
};
const mockSluttrapportMal: SluttrapportStatusDto = {
  sluttrapportId: "2f7a10-0000-4000-8000-000000000001",
  filnavn: "sluttrapport-ekspertbistand.pdf",
  opprettet: "2026-10-30T12:30:00Z",
  storrelse: mockPdfBytes.length,
  status: "MOTTATT",
  vurdertAvIdent: null,
  vurdertAvNavn: null,
  vurdertTidspunkt: null,
  begrunnelse: null,
};
// Egen kopi per sak, så en vurdering på én sak ikke endrer en annen.
const mockDokumentTilstand = new Map<
  string,
  { refusjon: RefusjonStatusDto; sluttrapport: SluttrapportStatusDto }
>();
const bekreftetSluttrapport = (sluttrapport: SluttrapportStatusDto, vurdertAv = kollega) => {
  sluttrapport.status = "BEKREFTET";
  sluttrapport.vurdertAvIdent = vurdertAv.ident;
  sluttrapport.vurdertAvNavn = vurdertAv.navn;
  sluttrapport.vurdertTidspunkt = "2026-10-31T08:00:00Z";
};
const mockForelopigRefusjonsvurdering = {
  versjon: 1,
  utfall: "GODKJENN" as const,
  godkjentBelopKroner: mockRefusjonMal.belopKroner,
  begrunnelseArbeidsgiver: null,
  innstiltAvIdent: kollega.ident,
  innstiltAvNavn: kollega.navn,
  sendtTidspunkt: "2026-10-31T09:10:00Z",
};
const mockDokumentStart: Record<
  string,
  (tilstand: { refusjon: RefusjonStatusDto; sluttrapport: SluttrapportStatusDto }) => void
> = {
  [mockRefusjonTilBeslutningSakId]: ({ refusjon, sluttrapport }) => {
    bekreftetSluttrapport(sluttrapport);
    refusjon.status = "TIL_BESLUTNING";
    refusjon.forelopigVurdering = { ...mockForelopigRefusjonsvurdering };
  },
  [mockRefusjonGodkjentSakId]: ({ refusjon, sluttrapport }) => {
    bekreftetSluttrapport(sluttrapport);
    refusjon.status = "GODKJENT";
    refusjon.forelopigVurdering = { ...mockForelopigRefusjonsvurdering };
    refusjon.beslutterIdent = mockBeslutter.ident;
    refusjon.beslutterNavn = mockBeslutter.navn;
    refusjon.vedtak = {
      forelopigVurderingVersjon: 1,
      utfall: mockForelopigRefusjonsvurdering.utfall,
      godkjentBelopKroner: mockRefusjonMal.belopKroner,
      fattetAvNavn: mockBeslutter.navn,
      fattetTidspunkt: "2026-11-01T10:00:00Z",
    };
  },
  [mockRefusjonKlarSakId]: ({ sluttrapport }) => bekreftetSluttrapport(sluttrapport),
};
const mockDokumenter = (sakId: string) => {
  let tilstand = mockDokumentTilstand.get(sakId);
  if (!tilstand) {
    tilstand = structuredClone({ refusjon: mockRefusjonMal, sluttrapport: mockSluttrapportMal });
    mockDokumentStart[sakId]?.(tilstand);
    mockDokumentTilstand.set(sakId, tilstand);
  }
  return tilstand;
};

const mockForhandsvarselTilstand = new Map<string, Refusjonsforhandsvarsel>();
const mockVurderingssendinger = new Map<string, { sakId: string; kravId: string }>();
let nesteMockSendingId = 1;
const mockForhandsvarselFor = (sakId: string, kravId: string) => {
  const nokkel = `${sakId}/${kravId}`;
  let varsel = mockForhandsvarselTilstand.get(nokkel);
  if (!varsel) {
    varsel = {
      id: null,
      status: "IKKE_SENDT",
      begrunnelseArbeidsgiver: null,
      sendtTidspunkt: null,
      svarfrist: null,
      journalfoert: false,
      varslet: false,
      kanSvare: false,
      stengtArsak: null,
      svar: null,
    };
    mockForhandsvarselTilstand.set(nokkel, varsel);
  }
  return varsel;
};

// Speiler beslutterhindringen for refusjonskrav i backend.
const kanTildeleMegSomRefusjonsbeslutter = (refusjon: RefusjonStatusDto) =>
  mockRoller.beslutter &&
  refusjon.status === "TIL_BESLUTNING" &&
  refusjon.forelopigVurdering !== null &&
  refusjon.forelopigVurdering.innstiltAvIdent !== mockInnloggetAnsatt.id &&
  refusjon.beslutterIdent !== mockInnloggetAnsatt.id;

const mockRefusjonsoppgave = (sakId: string): "REFUSJON" | "REFUSJON_RETUR" =>
  mockSaker
    .find((element) => element.sakId === sakId)
    ?.innsendingsoppgaver?.some((oppgave) => oppgave.oppgavetype === "REFUSJON_RETUR")
    ? "REFUSJON_RETUR"
    : "REFUSJON";

const settInnsendingsoppgave = (
  sakId: string,
  fra: Innsendingsoppgave["oppgavetype"],
  til: Innsendingsoppgave["oppgavetype"] | null
) => {
  const sak = mockSaker.find((element) => element.sakId === sakId);
  if (!sak) return;
  const mottatt =
    sak.innsendingsoppgaver?.find((oppgave) => oppgave.oppgavetype === fra)?.mottatt ??
    new Date().toISOString();
  const andre = (sak.innsendingsoppgaver ?? []).filter((oppgave) => oppgave.oppgavetype !== fra);
  sak.innsendingsoppgaver = til ? [...andre, { oppgavetype: til, mottatt }] : andre;
};

// Speiler kontrollene før beslutter godkjenner eller returnerer et refusjonskrav.
const refusjonsbeslutterHindring = (refusjon: RefusjonStatusDto): Response | null => {
  if (!mockRoller.beslutter) return HttpResponse.json({ kode: "MANGLER_ROLLE" }, { status: 403 });
  if (refusjon.status !== "TIL_BESLUTNING" || !refusjon.forelopigVurdering)
    return HttpResponse.json({ kode: "REFUSJONSKRAV_ENDRET" }, { status: 409 });
  if (refusjon.forelopigVurdering.innstiltAvIdent === mockInnloggetAnsatt.id)
    return HttpResponse.json({ kode: "BESLUTTER_INHABIL" }, { status: 403 });
  if (refusjon.beslutterIdent !== mockInnloggetAnsatt.id)
    return HttpResponse.json({ kode: "IKKE_TILDELT_BESLUTTER" }, { status: 403 });
  return null;
};

// Speiler oppgavetype i backend.
const oppgavetype = (status: Saksstatus, harRetur = false): Oppgavetype | null => {
  switch (status) {
    case "OPPRETTET":
      return "SOKNAD";
    case "UNDER_BEHANDLING":
      return harRetur ? "SOKNAD_RETUR" : "SOKNAD";
    case "TIL_BESLUTNING":
      return "SOKNAD_BESLUTTER";
    default:
      return null;
  }
};

const harOppgaveForMeg = (type: Oppgavetype | null) =>
  (mockRoller.saksbehandler &&
    (type === "SOKNAD" ||
      type === "SOKNAD_RETUR" ||
      type === "REFUSJON" ||
      type === "REFUSJON_RETUR" ||
      type === "SLUTTRAPPORT")) ||
  (mockRoller.beslutter && (type === "SOKNAD_BESLUTTER" || type === "REFUSJON_BESLUTTER"));

type BeslutterTildelingHindring =
  "MANGLER_ROLLE" | "UGYLDIG_STATUS" | "INHABIL" | "HAR_SAKEN_ALLEREDE";

// Speiler beslutterTildelingHindring i backend.
const beslutterTildelingHindring = (
  sak: Pick<SakInfo, "sakId" | "status" | "beslutterIdent">
): BeslutterTildelingHindring | null => {
  const innstiltAvIdent = forelopigVedtakStore.get(sak.sakId)?.innstiltAvIdent ?? null;
  if (!mockRoller.beslutter) return "MANGLER_ROLLE";
  if (sak.status !== "TIL_BESLUTNING") return "UGYLDIG_STATUS";
  if (innstiltAvIdent === null || innstiltAvIdent === mockInnloggetAnsatt.id) return "INHABIL";
  if (sak.beslutterIdent === mockInnloggetAnsatt.id) return "HAR_SAKEN_ALLEREDE";
  return null;
};

// Uten maskering. Listesvaret maskeres i `utenDeltaker`, detaljene avvises i `deltakerAvvist`.
type MockListeElement = SakListeElement & {
  soknad: SakListeElement["soknad"] & {
    virksomhet: NonNullable<SakListeElement["soknad"]["virksomhet"]>;
    ansattNavn: string;
  };
};

// Speiler kodeverket `geografi` i Norg.
const mockKommunenavn: Record<string, string> = {
  "4201": "Risør",
  "4202": "Grimstad",
  "4203": "Arendal",
  "4204": "Kristiansand",
  "4205": "Lindesnes",
  "1103": "Stavanger",
};
const agderKommuner = ["4204", "4203", "4202", "4205", "4201"];

const mockKommune = (index: number, kommunenummer: string | null | undefined, arena: boolean) => {
  if (kommunenummer !== undefined) return kommunenummer;
  if (arena || index % 6 === 5) return null;
  return agderKommuner[index % agderKommuner.length];
};

const mockVirksomhetstyper: Virksomhetstype[] = ["PRIVAT", "KOMMUNAL", "STATLIG", "UKJENT"];

const tilListeElement = (
  {
    soknad,
    skjermet = false,
    deltakerAvvist,
    kommunenummer: oppgittKommune,
    innsendingsoppgaver: _innsendingsoppgaver,
    ...mockSak
  }: MockSak,
  index: number,
  innsendingsoppgave?: Innsendingsoppgave
): MockListeElement => {
  const sak = {
    kildeTilBehandling: "EKSPERTBISTAND" as const,
    behandlendeEnhet: "4710",
    beslutterIdent: null,
    beslutterNavn: null,
    arenaSakId: null,
    adressebeskyttelse: null,
    ...mockSak,
  };
  const kommunenummer = mockKommune(index, oppgittKommune, sak.kildeTilBehandling === "ARENA");
  const vedtak = forelopigVedtakStore.get(sak.sakId);
  const type =
    innsendingsoppgave?.oppgavetype ?? oppgavetype(sak.status, returStore.has(sak.sakId));
  // Speiler backend: på beslutterrader for refusjon gjelder beslutterfeltene kravet.
  const refusjonsbeslutter =
    type === "REFUSJON_BESLUTTER"
      ? (() => {
          const { refusjon } = mockDokumenter(sak.sakId);
          return {
            beslutterIdent: refusjon.beslutterIdent,
            beslutterNavn: refusjon.beslutterNavn,
            kanTildeleMegSomBeslutter: kanTildeleMegSomRefusjonsbeslutter(refusjon),
          };
        })()
      : null;
  const element: MockListeElement = {
    ...sak,
    // Speiler backend: søknadens beslutter vises ikke på rader for innsendinger.
    ...(innsendingsoppgave ? { beslutterIdent: null, beslutterNavn: null } : {}),
    mottatt: innsendingsoppgave?.mottatt ?? soknad.innsendtTidspunkt,
    kommunenummer,
    kommunenavn: kommunenummer ? (mockKommunenavn[kommunenummer] ?? null) : null,
    virksomhetstype:
      sak.kildeTilBehandling === "ARENA"
        ? "UKJENT"
        : mockVirksomhetstyper[index % mockVirksomhetstyper.length],
    kanTildeleMeg: sak.saksbehandlerIdent === null && kanTildeles({ ...sak, oppgavetype: type }),
    oppgavetype: type,
    harOppgaveForMeg: harOppgaveForMeg(type),
    skjermet,
    adressebeskyttelse: deltakerAvvist ? null : sak.adressebeskyttelse,
    deltakerTilgang: deltakerAvvist ? { avvist: true, kode: deltakerAvvist } : null,
    kanTildeleMegSomBeslutter:
      beslutterTildelingHindring(sak) === null &&
      (sak.beslutterIdent === null || sak.beslutterIdent === vedtak?.innstiltAvIdent),
    tiltaksperiodeFra: vedtak?.tiltaksperiodeFra ?? null,
    tiltaksperiodeTil: vedtak?.tiltaksperiodeTil ?? null,
    soknad: {
      soknadId: soknad.soknadId,
      status: soknad.status ?? "innsendt",
      innsendtTidspunkt: soknad.innsendtTidspunkt,
      virksomhet: {
        virksomhetsnummer: String(876543210 + index),
        virksomhetsnavn: soknad.virksomhetsnavn,
      },
      ansattNavn: soknad.ansattNavn,
      startdato: soknad.startdato,
    },
  };
  return refusjonsbeslutter ? { ...element, ...refusjonsbeslutter } : element;
};

// Speiler `saksbehandleroppgaveForInnsendinger` i Oppgavetype.kt: maks én saksbehandleroppgave per sak.
const synligeOppgaver = (sak: MockSak): Innsendingsoppgave[] => {
  const oppgaver = sak.innsendingsoppgaver ?? [];
  const sluttrapport = oppgaver.find((oppgave) => oppgave.oppgavetype === "SLUTTRAPPORT");
  const dokumenter = mockDokumentSaker.has(sak.sakId) ? mockDokumenter(sak.sakId) : null;
  // Et kontrollert krav venter til sluttrapporten er bekreftet.
  const refusjonKlar =
    !dokumenter ||
    dokumenter.refusjon.status !== "KONTROLLERT" ||
    dokumenter.sluttrapport.status === "BEKREFTET";
  const refusjon = refusjonKlar
    ? oppgaver.find(
        (oppgave) => oppgave.oppgavetype === "REFUSJON" || oppgave.oppgavetype === "REFUSJON_RETUR"
      )
    : undefined;
  const saksbehandleroppgave =
    sluttrapport && refusjon
      ? Date.parse(refusjon.mottatt) < Date.parse(sluttrapport.mottatt)
        ? refusjon
        : sluttrapport
      : (sluttrapport ?? refusjon);
  const beslutter = oppgaver.filter((oppgave) => oppgave.oppgavetype === "REFUSJON_BESLUTTER");
  return saksbehandleroppgave ? [saksbehandleroppgave, ...beslutter] : beslutter;
};

const alleSaker = (): MockListeElement[] =>
  mockSaker.flatMap((sak, index) => {
    const oppgaver = synligeOppgaver(sak);
    return oppgaver.length
      ? oppgaver.map((oppgave) => tilListeElement(sak, index, oppgave))
      : [tilListeElement(sak, index)];
  });

// Speiler `utenDeltaker` i SakApi.kt.
const utenDeltaker = (sak: MockListeElement): SakListeElement =>
  sak.deltakerTilgang?.avvist
    ? {
        ...sak,
        skjermet: false,
        kanTildeleMeg: false,
        kanTildeleMegSomBeslutter: false,
        kommunenummer: null,
        kommunenavn: null,
        virksomhetstype: null,
        soknad: { ...sak.soknad, virksomhet: null, ansattNavn: null },
      }
    : sak;

const avvisningsbegrunnelse: Record<string, string> = {
  AVVIST_SKJERMING: "Du har ikke tilgang til Nav-ansatte og andre skjermede brukere",
  AVVIST_FORTROLIG_ADRESSE: "Du har ikke tilgang til brukere med fortrolig adresse",
  AVVIST_STRENGT_FORTROLIG_ADRESSE: "Du har ikke tilgang til brukere med strengt fortrolig adresse",
};

const deltakerAvvist = (sak: SakListeElement): Response | null => {
  const kode = sak.deltakerTilgang?.avvist ? sak.deltakerTilgang.kode : null;
  if (!kode) return null;
  return HttpResponse.json(
    {
      kode,
      begrunnelse: avvisningsbegrunnelse[kode] ?? "Du har ikke tilgang til saken.",
      feilId: crypto.randomUUID(),
    },
    { status: 403 }
  );
};

const mineEnheter = new Set(mockInnloggetAnsatt.enheter.map((e) => e.nummer));

let saksfilter: { enhet: string; kommuner: string[]; virksomhetstyper: Virksomhetstype[] } | null =
  null;

// I enum-rekkefølgen backend lagrer i.
const virksomhetstyper = Object.keys(virksomhetstypeVisning) as Virksomhetstype[];

const tilKommune = (nummer: string): Kommune => ({ nummer, navn: mockKommunenavn[nummer] ?? null });

// Speiler backend: saker uten enhet, eller på enhet saksbehandler ikke har tilgang til, er skjult.
const harTilgangTilEnhet = (sak: SakListeElement) =>
  !!sak.behandlendeEnhet && mineEnheter.has(sak.behandlendeEnhet);

// Speiler OpprettSak: noen vilkår opprettes som oppfylt, uten ident og tidspunkt.
const lagVilkårsvurdering = (): VilkarsvurderingDTO[] =>
  (Object.keys(VILKAR_TEKSTER) as VilkarId[]).map((vilkar) => ({
    vilkar,
    godkjent: AUTOMATISK_OPPFYLTE_VILKAR.has(vilkar) ? true : null,
  }));

const estimertKostnad = (sakId: string) =>
  mockSaker.find((s) => s.sakId === sakId)?.soknad.estimertKostnad ?? "22000";

const lagSakDetaljer = ({ soknad: element, ...listeSak }: MockListeElement): SakDetaljer => {
  const opprinnelig = mockSaker.find((s) => s.sakId === listeSak.sakId);
  // Detaljene viser alltid søknadens beslutter, også når listeraden gjelder en innsending.
  const sak = {
    ...listeSak,
    beslutterIdent: opprinnelig?.beslutterIdent ?? null,
    beslutterNavn: opprinnelig?.beslutterNavn ?? null,
  };
  return lagSakDetaljerFraSak(sak, element);
};

const lagSakDetaljerFraSak = (
  sak: Omit<MockListeElement, "soknad">,
  element: MockListeElement["soknad"]
): SakDetaljer => ({
  ...sak,
  kanTildeleMeg: kanTildeles(sak),
  kanTildeleMegSomBeslutter: beslutterTildelingHindring(sak) === null,
  forelopigVedtak: forelopigVedtakStore.get(sak.sakId) ?? null,
  sisteRetur: returStore.get(sak.sakId) ?? null,
  vedtak: vedtakStore.get(sak.sakId) ?? null,
  avsluttUtenVedtak: avsluttUtenVedtakStore.get(sak.sakId) ?? null,
  foreslattKostnadssted:
    sak.kildeTilBehandling === "EKSPERTBISTAND"
      ? foreslattKostnadssted(sak.behandlendeEnhet)
      : null,
  innsendinger: mockInnsendinger(sak.sakId),
  harSluttrapport: harMockInnsending(sak.sakId, "SLUTTRAPPORT"),
  harRefusjonskrav: harMockInnsending(sak.sakId, "REFUSJON"),
  soknad: {
    soknadId: element.soknadId,
    status: element.status,
    innsendtTidspunkt: element.innsendtTidspunkt,
    virksomhet: {
      ...element.virksomhet,
      kontaktperson: {
        navn: "Merete Ferrari",
        epost: "merete@byggogfiks.as",
        telefonnummer: "94342112",
      },
      beliggenhetsadresse: "Drammensveien 123\n3033 Drammen",
    },
    ansatt: {
      fnr: "12018434566",
      navn: element.ansattNavn,
    },
    ekspert: {
      navn: "Eivind Ekspertsen",
      virksomhet: "Eksperter AS",
      virksomhetNavn: "Eksperter AS",
      virksomhetOrgnr: "409231445",
      kompetanse: "Arbeidsterapeut",
      godkjentUtdanningEllerAutorisasjon: ["Arbeidsterapeut"],
      relevantKompetanse: ["Ergonomi"],
    },
    behovForBistand: {
      begrunnelse:
        "Den ansatte har jobbet i virksomheten som salgsmedarbeider (både dag- og kveldstid) de siste 3 årene i en 80 % stilling.",
      tilrettelegging:
        "Den ansatte har hatt hyppig sykefravær det siste året på opptil en uke. Vi har prøvd fleksitid, men det var vanskelig å få til med vaktplanen og de øvrige ansatte.",
      behov:
        "Arbeidsevnevurdering og råd om hvordan arbeidsplassen kan tilrettelegges slik at den ansatte kan stå i jobb.",
      timer: "8",
      estimertKostnad: estimertKostnad(sak.sakId),
      startdato: element.startdato,
    },
    nav: {
      kontaktperson: "Nils Navesen",
    },
  },
});

const vilkårStore = new Map<string, VilkarsvurderingDTO[]>([
  [
    "9c2f7a10-0000-4000-8000-000000002018",
    lagVilkårsvurdering().map((v) => ({
      ...v,
      godkjent: true,
      vurdertAvIdent: mockInnloggetAnsatt.id,
      vurdertTidspunkt: "2026-10-26T12:00:00Z",
    })),
  ],
  [
    "9c2f7a10-0000-4000-8000-000000002010",
    lagVilkårsvurdering().map((v) => ({
      ...v,
      godkjent: v.vilkar !== "DELTAKER_HAR_SYKEFRAVAERSHISTORIKK",
      vurdertAvIdent: mockInnloggetAnsatt.id,
      vurdertTidspunkt: "2026-10-30T12:00:00Z",
    })),
  ],
]);

function hentVilkårsvurdering(sakId: string): VilkarsvurderingDTO[] {
  const eksisterende = vilkårStore.get(sakId);
  if (eksisterende) return eksisterende;

  const vurderinger = lagVilkårsvurdering();
  vilkårStore.set(sakId, vurderinger);
  return vurderinger;
}

const erMottaker = (verdi: string | null): verdi is Mottaker =>
  verdi === "deltaker" || verdi === "arbeidsgiver";

// Speiler backend sin `valider()` for `<` og `>`: første tekstfelt med brudd gir 400 med feltstien.
function ugyldigInput(verdi: unknown, sti = ""): Response | null {
  if (typeof verdi === "string") {
    if (!/[<>]/.test(verdi)) return null;
    return HttpResponse.json(
      {
        kode: "UGYLDIG_INPUT",
        message: `Ugyldig verdi i felt '${sti}': inneholder < eller >`,
        felt: sti,
      },
      { status: 400 }
    );
  }
  if (Array.isArray(verdi)) {
    for (const [index, element] of verdi.entries()) {
      const feil = ugyldigInput(element, `${sti}[${index}]`);
      if (feil) return feil;
    }
  } else if (verdi && typeof verdi === "object") {
    for (const [nøkkel, barn] of Object.entries(verdi)) {
      const feil = ugyldigInput(barn, sti ? `${sti}.${nøkkel}` : nøkkel);
      if (feil) return feil;
    }
  }
  return null;
}

// Speiler AvsluttUtenVedtakApi.kt: kilde, saksbehandler på saken, gyldig input og til slutt status.
function avsluttUtenVedtakFeil(
  sak: MockListeElement,
  body: unknown,
  sjekkStatus = true
): Response | null {
  if (sak.kildeTilBehandling === "ARENA") {
    return HttpResponse.json(
      { kode: "SAK_UGYLDIG_KILDE", message: "Saken behandles i Arena" },
      { status: 409 }
    );
  }
  if (sak.saksbehandlerIdent !== mockInnloggetAnsatt.id) {
    return HttpResponse.json(
      { kode: "IKKE_TILDELT_SAK", begrunnelse: "Du er ikke tildelt saken" },
      { status: 403 }
    );
  }
  const feil = ugyldigInput(body);
  if (feil) return feil;
  const input = body as Partial<AvsluttUtenVedtak> | null;
  if (
    !input ||
    (input.arsak !== "SOKNAD_TRUKKET" && input.arsak !== "SOKNAD_AVVIST") ||
    !input.tekstDeltaker?.trim() ||
    !input.tekstArbeidsgiver?.trim()
  ) {
    return HttpResponse.json({ message: "ugyldig avslutning uten vedtak" }, { status: 400 });
  }
  if (sjekkStatus && sak.status !== "UNDER_BEHANDLING" && sak.status !== "TIL_BESLUTNING") {
    return HttpResponse.json(
      { kode: "SAK_UGYLDIG_STATUS", message: "Saken kan ikke avsluttes i denne statusen" },
      { status: 409 }
    );
  }
  return null;
}

async function mockVedtaksbrev() {
  const pdf = await fetch(bypass("/mock/eksempel.pdf")).then((r) => r.arrayBuffer());
  return new HttpResponse(pdf, {
    headers: { "Content-Type": "application/pdf", "Cache-Control": "no-store" },
  });
}

// Speiler backend: 404 når saken ikke finnes, 403 når saksbehandler mangler tilgang til enheten.
function saksnotatSkrivefeil(sak: MockListeElement): Response | null {
  if (sak.kildeTilBehandling !== "ARENA") return null;
  return HttpResponse.json(
    { kode: "SAK_UGYLDIG_KILDE", message: "Arena-saker har ikke notater." },
    { status: 409 }
  );
}

function saksnotatTekstfeil(tekst: string): Response | null {
  if (tekst.length > 0 && tekst.length <= 1000 && !/[<>]/.test(tekst)) return null;
  return HttpResponse.json({ kode: "UGYLDIG_INPUT", message: "Ugyldig notat." }, { status: 400 });
}

function finnEgetSaksnotat(sakId: string, notatId: string): Saksnotat | Response {
  const notat = mockSaksnotater.get(sakId)?.find((n) => n.notatId === notatId);
  if (!notat) return HttpResponse.json({ message: "Fant ikke notat." }, { status: 404 });
  if (notat.skrevetAvIdent !== mockInnloggetAnsatt.id) {
    return HttpResponse.json(
      { kode: "IKKE_EGET_NOTAT", message: "Du kan bare endre eller slette egne notater" },
      { status: 403 }
    );
  }
  return notat;
}

function loggSaksnotat(tekst: string) {
  mockSakslogg.unshift(
    innslag(
      `notat-${Date.now()}`,
      new Date().toISOString(),
      "SAKSBEHANDLER",
      mockInnloggetAnsatt.navn,
      tekst
    )
  );
}

function finnMockRefusjonskrav(sakId: string, kravId: string) {
  const sak = finnSakMedTilgang(sakId);
  if (sak instanceof Response) return sak;
  const { refusjon, sluttrapport } = mockDokumenter(sak.sakId);
  if (!harMockInnsending(sak.sakId, "REFUSJON") || kravId !== refusjon.refusjonskravId)
    return HttpResponse.json({ message: "Fant ikke refusjonskravet" }, { status: 404 });
  return { sak, refusjon, sluttrapport };
}

function forberedMockForhandsvarsel(sakId: string, kravId: string) {
  const funnet = finnMockRefusjonskrav(sakId, kravId);
  if (funnet instanceof Response) return funnet;
  const { sak, refusjon, sluttrapport } = funnet;
  if (!mockRoller.saksbehandler || sak.saksbehandlerIdent !== mockInnloggetAnsatt.id)
    return HttpResponse.json({ kode: "IKKE_TILDELT_SAK" }, { status: 403 });
  if (sak.kildeTilBehandling === "ARENA")
    return HttpResponse.json({ kode: "SAK_UGYLDIG_KILDE" }, { status: 409 });
  if (sak.status !== "INNVILGET")
    return HttpResponse.json({ kode: "SAK_UGYLDIG_STATUS" }, { status: 409 });
  if (refusjon.status !== "KONTROLLERT")
    return HttpResponse.json({ kode: "REFUSJONSKRAV_ENDRET" }, { status: 409 });
  if (sluttrapport.status !== "BEKREFTET")
    return HttpResponse.json({ kode: "SLUTTRAPPORT_IKKE_BEKREFTET" }, { status: 409 });
  const varsel = mockForhandsvarselFor(sak.sakId, kravId);
  if (varsel.status === "SENDT" || varsel.status === "BESTILT")
    return HttpResponse.json({ kode: "FORHÅNDSVARSEL_ALLEREDE_SENDT" }, { status: 409 });
  return { sak, refusjon, varsel };
}

async function forberedMockRefusjonsvurdering(sakId: string, kravId: string, request: Request) {
  const funnet = finnMockRefusjonskrav(sakId, kravId);
  if (funnet instanceof Response) return funnet;
  const { sak, refusjon, sluttrapport } = funnet;
  if (!mockRoller.saksbehandler || sak.saksbehandlerIdent !== mockInnloggetAnsatt.id)
    return HttpResponse.json({ kode: "IKKE_TILDELT_SAK" }, { status: 403 });
  if (sak.kildeTilBehandling === "ARENA")
    return HttpResponse.json({ kode: "SAK_UGYLDIG_KILDE" }, { status: 409 });
  if (sak.status !== "INNVILGET")
    return HttpResponse.json({ kode: "SAK_UGYLDIG_STATUS" }, { status: 409 });
  if (refusjon.status !== "KONTROLLERT")
    return HttpResponse.json({ kode: "REFUSJONSKRAV_ENDRET" }, { status: 409 });
  if (sluttrapport.status !== "BEKREFTET")
    return HttpResponse.json({ kode: "SLUTTRAPPORT_IKKE_BEKREFTET" }, { status: 409 });
  const body: unknown = await request.json();
  if (
    !body ||
    typeof body !== "object" ||
    Array.isArray(body) ||
    !("utfall" in body) ||
    (body.utfall !== "GODKJENN" &&
      body.utfall !== "GODKJENN_REDUSERT" &&
      body.utfall !== "AVSLAA") ||
    !("forhandsvarselId" in body) ||
    !("arbeidsgiverSvarId" in body) ||
    (body.forhandsvarselId !== null && typeof body.forhandsvarselId !== "string") ||
    (body.arbeidsgiverSvarId !== null && typeof body.arbeidsgiverSvarId !== "string")
  )
    return HttpResponse.json({ message: "Ugyldig utfall" }, { status: 400 });
  if (
    Object.keys(body).some(
      (key) =>
        ![
          "utfall",
          "forhandsvarselId",
          "arbeidsgiverSvarId",
          "godkjentBelopKroner",
          "begrunnelseArbeidsgiver",
        ].includes(key)
    )
  )
    return HttpResponse.json({ message: "Ugyldige vurderingsfelter" }, { status: 400 });
  const utfall: Refusjonsutfall = body.utfall;
  const forhandsvarsel = mockForhandsvarselFor(sak.sakId, kravId);
  if (forhandsvarsel.status === "SENDT") {
    if (
      body.forhandsvarselId !== forhandsvarsel.id ||
      body.arbeidsgiverSvarId !== (forhandsvarsel.svar?.id ?? null)
    )
      return HttpResponse.json({ kode: "FORHÅNDSVARSEL_ENDRET" }, { status: 409 });
  } else if (forhandsvarsel.status !== "IKKE_SENDT" && forhandsvarsel.status !== "FEILET") {
    return HttpResponse.json({ kode: "FORHÅNDSVARSEL_IKKE_KLART" }, { status: 409 });
  } else if (body.forhandsvarselId !== null || body.arbeidsgiverSvarId !== null) {
    return HttpResponse.json({ kode: "FORHÅNDSVARSEL_ENDRET" }, { status: 409 });
  }
  const foreslattBelop = "godkjentBelopKroner" in body ? body.godkjentBelopKroner : null;
  const foreslattBegrunnelse =
    "begrunnelseArbeidsgiver" in body ? body.begrunnelseArbeidsgiver : null;
  let godkjentBelopKroner = refusjon.belopKroner;
  let begrunnelseArbeidsgiver: string | null = null;
  if (utfall === "AVSLAA") {
    if (forhandsvarsel.status !== "SENDT" || !forhandsvarsel.id)
      return HttpResponse.json({ kode: "FORHÅNDSVARSEL_IKKE_SENDT" }, { status: 409 });
    if (
      "godkjentBelopKroner" in body ||
      typeof foreslattBegrunnelse !== "string" ||
      !foreslattBegrunnelse.trim() ||
      foreslattBegrunnelse.trim().length > MAKS_BEGRUNNELSE_REFUSJON
    )
      return HttpResponse.json({ message: "Ugyldig avslagsbegrunnelse" }, { status: 400 });
    godkjentBelopKroner = 0;
    begrunnelseArbeidsgiver = foreslattBegrunnelse.trim();
  } else if (utfall === "GODKJENN_REDUSERT") {
    if (
      typeof foreslattBelop !== "number" ||
      !Number.isSafeInteger(foreslattBelop) ||
      foreslattBelop <= 0 ||
      foreslattBelop >= refusjon.belopKroner
    )
      return HttpResponse.json({ message: "Ugyldig korrigert beløp" }, { status: 400 });
    if (
      typeof foreslattBegrunnelse !== "string" ||
      !foreslattBegrunnelse.trim() ||
      foreslattBegrunnelse.trim().length > MAKS_BEGRUNNELSE_REFUSJON
    )
      return HttpResponse.json({ message: "Ugyldig begrunnelse" }, { status: 400 });
    godkjentBelopKroner = foreslattBelop;
    begrunnelseArbeidsgiver = foreslattBegrunnelse.trim();
  } else if ("godkjentBelopKroner" in body || "begrunnelseArbeidsgiver" in body) {
    return HttpResponse.json({ message: "Reduksjonsfelter skal ikke settes" }, { status: 400 });
  }
  if (
    utfall !== "AVSLAA" &&
    (refusjon.innvilgetBelopKroner === null || godkjentBelopKroner > refusjon.innvilgetBelopKroner)
  )
    return HttpResponse.json({ kode: "BELOP_OVER_TILSKUDD" }, { status: 409 });
  return {
    sak,
    refusjon,
    utfall,
    godkjentBelopKroner,
    begrunnelseArbeidsgiver,
    forhandsvarselId: body.forhandsvarselId,
    arbeidsgiverSvarId: body.arbeidsgiverSvarId,
  };
}

function finnSakMedTilgang(sakId: string): MockListeElement | Response {
  const sak = alleSaker().find((s) => s.sakId === sakId);
  if (!sak) {
    return HttpResponse.json({ message: "fant ikke sak" }, { status: 404 });
  }
  if (!harTilgangTilEnhet(sak)) {
    return HttpResponse.json(
      {
        kode: "IKKE_TILGANG_ENHET",
        begrunnelse: "Du har ikke tilgang til enheten som behandler saken",
      },
      { status: 403 }
    );
  }
  const avvist = deltakerAvvist(sak);
  if (avvist) return avvist;
  return sak;
}

const RETUR_ARSAKER: ReturArsak[] = ["FEIL_REGELFORSTAELSE", "FEIL_FAKTA", "ANNET"];

// Speiler sjekkBeslutterTilgang og beslutningHindring i BeslutterApi.
function beslutningAvvist(
  sak: SakListeElement,
  forelopigVedtakVersjon: unknown,
  sjekkHabilitet: boolean
): Response | null {
  if (!mockRoller.beslutter) {
    return HttpResponse.json(
      { kode: "MANGLER_ROLLE", begrunnelse: "krever rolle beslutter" },
      { status: 403 }
    );
  }
  if (sak.kildeTilBehandling === "ARENA") {
    return HttpResponse.json(
      { kode: "SAK_UGYLDIG_KILDE", message: "Saken behandles i Arena" },
      { status: 409 }
    );
  }
  if (sak.beslutterIdent !== mockInnloggetAnsatt.id) {
    return HttpResponse.json(
      { kode: "IKKE_TILDELT_SAK", begrunnelse: "Du er ikke tildelt saken som beslutter" },
      { status: 403 }
    );
  }
  if (typeof forelopigVedtakVersjon !== "number") {
    return HttpResponse.json({ message: "ugyldig input" }, { status: 400 });
  }
  const siste = forelopigVedtakStore.get(sak.sakId);
  if (sak.status !== "TIL_BESLUTNING") {
    return HttpResponse.json(
      { kode: "SAK_UGYLDIG_STATUS", message: "Saken er ikke til beslutning" },
      { status: 409 }
    );
  }
  if (!siste || siste.versjon !== forelopigVedtakVersjon) {
    return HttpResponse.json(
      { kode: "FORELOPIG_VEDTAK_ENDRET", message: "Det foreløpige vedtaket er endret" },
      { status: 409 }
    );
  }
  if (sjekkHabilitet && siste.innstiltAvIdent === mockInnloggetAnsatt.id) {
    return HttpResponse.json(
      {
        kode: "BESLUTTER_INHABIL",
        begrunnelse: "Du sendte det foreløpige vedtaket og kan ikke fatte vedtaket",
      },
      { status: 403 }
    );
  }
  return null;
}

export const handlers = [
  http.get(SESSION_URL, () =>
    HttpResponse.json({
      session: {
        ends_in_seconds: 3600,
      },
    })
  ),
  http.get("/api/saksbehandling/v1/meg", () => HttpResponse.json(mockInnloggetAnsatt)),
  http.get(SAKSBEHANDLING_SAKSFILTER_URL, () =>
    HttpResponse.json(
      saksfilter
        ? {
            enhet: saksfilter.enhet,
            kommuner: saksfilter.kommuner.map(tilKommune),
            virksomhetstyper: saksfilter.virksomhetstyper,
          }
        : { enhet: null, kommuner: [], virksomhetstyper: [] }
    )
  ),
  // Speiler `valider()` og deserialiseringen i SaksfilterApi.kt.
  http.put(SAKSBEHANDLING_SAKSFILTER_URL, async ({ request }) => {
    const body = (await request.json()) as {
      enhet: string;
      kommuner: string[];
      virksomhetstyper?: string[];
    };
    const ugyldig = (felt: string, aarsak: string) =>
      HttpResponse.json(
        { kode: "UGYLDIG_INPUT", message: `Ugyldig verdi i felt '${felt}': ${aarsak}`, felt },
        { status: 400 }
      );
    if (!mineEnheter.has(body.enhet)) return ugyldig("enhet", "ikke en av enhetene dine");
    const feil = body.kommuner.findIndex((k) => !/^\d{4}$/.test(k));
    if (feil >= 0) return ugyldig(`kommuner[${feil}]`, "må være fire sifre");
    if (
      !body.virksomhetstyper ||
      body.virksomhetstyper.some((v) => !virksomhetstyper.includes(v as Virksomhetstype))
    ) {
      return HttpResponse.json({ message: "Ugyldig forespørsel" }, { status: 400 });
    }
    const valgte = new Set(body.virksomhetstyper);
    saksfilter = {
      enhet: body.enhet,
      kommuner: [...new Set(body.kommuner)].sort(),
      virksomhetstyper: virksomhetstyper.filter((v) => valgte.has(v)),
    };
    return new HttpResponse(null, { status: 204 });
  }),
  http.get(SAKSBEHANDLING_SAKER_URL, () =>
    HttpResponse.json({
      saker: alleSaker().filter(harTilgangTilEnhet).map(utenDeltaker),
      tilgangssjekkFeilet: false,
    })
  ),
  http.get("/api/saksbehandling/v1/saker/:sakId", ({ params }) => {
    const sak = alleSaker().find((s) => s.sakId === params.sakId);
    if (!sak) {
      return HttpResponse.json({ message: "Fant ikke saken." }, { status: 404 });
    }
    if (!harTilgangTilEnhet(sak)) {
      return HttpResponse.json(
        {
          kode: "IKKE_TILGANG_ENHET",
          begrunnelse: "Du har ikke tilgang til enheten som behandler saken",
        },
        { status: 403 }
      );
    }
    const avvist = deltakerAvvist(sak);
    if (avvist) return avvist;
    return HttpResponse.json(lagSakDetaljer(sak));
  }),
  http.get(SAKSBEHANDLING_KONTONUMMER_URL(":orgnr"), () =>
    HttpResponse.json({ kontonummer: "12300422230" })
  ),
  http.get(SAKSBEHANDLING_REFUSJON_URL(":sakId"), ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (!harMockInnsending(sak.sakId, "REFUSJON") || sak.kildeTilBehandling === "ARENA") {
      return new HttpResponse(null, { status: 204 });
    }
    const { refusjon } = mockDokumenter(sak.sakId);
    return HttpResponse.json<RefusjonStatusDto>({
      ...refusjon,
      kanTildeleMegSomBeslutter: kanTildeleMegSomRefusjonsbeslutter(refusjon),
    });
  }),
  http.get("/api/saksbehandling/v1/saker/:sakId/refusjon/:kravId/forhandsvarsel", ({ params }) => {
    const funnet = finnMockRefusjonskrav(String(params.sakId), String(params.kravId));
    if (funnet instanceof Response) return funnet;
    return HttpResponse.json(mockForhandsvarselFor(funnet.sak.sakId, String(params.kravId)));
  }),
  http.get(
    "/api/saksbehandling/v1/saker/:sakId/refusjon/:kravId/forhandsvarsel/brev",
    async ({ params }) => {
      const funnet = finnMockRefusjonskrav(String(params.sakId), String(params.kravId));
      if (funnet instanceof Response) return funnet;
      const varsel = mockForhandsvarselFor(funnet.sak.sakId, String(params.kravId));
      if (varsel.status !== "SENDT" || !varsel.id)
        return HttpResponse.json({ message: "Fant ikke forhåndsvarselet." }, { status: 404 });
      return mockVedtaksbrev();
    }
  ),
  http.get(
    "/api/saksbehandling/v1/saker/:sakId/refusjon/:kravId/forhandsvarsel/svar/vedlegg/:vedleggId",
    ({ params }) => {
      const funnet = finnMockRefusjonskrav(String(params.sakId), String(params.kravId));
      if (funnet instanceof Response) return funnet;
      const varsel = mockForhandsvarselFor(funnet.sak.sakId, String(params.kravId));
      const vedlegg = varsel.svar?.vedlegg.find((element) => element.id === params.vedleggId);
      if (!vedlegg) return HttpResponse.json({ message: "Fant ikke vedlegget." }, { status: 404 });
      return new HttpResponse(mockPdfBytes, {
        headers: {
          "Content-Type": "application/pdf",
          "Content-Disposition": `attachment; filename="${vedlegg.filnavn}"`,
        },
      });
    }
  ),
  http.post(
    "/api/saksbehandling/v1/saker/:sakId/refusjon/:kravId/forhandsvarsel/forhandsvisning",
    async ({ params, request }) => {
      const forberedt = forberedMockForhandsvarsel(String(params.sakId), String(params.kravId));
      if (forberedt instanceof Response) return forberedt;
      const body: unknown = await request.json();
      if (
        !body ||
        typeof body !== "object" ||
        Array.isArray(body) ||
        !("begrunnelseArbeidsgiver" in body) ||
        typeof body.begrunnelseArbeidsgiver !== "string" ||
        !body.begrunnelseArbeidsgiver.trim() ||
        body.begrunnelseArbeidsgiver.trim().length > MAKS_BEGRUNNELSE_REFUSJON
      )
        return HttpResponse.json({ message: "Ugyldig begrunnelse" }, { status: 400 });
      return mockVedtaksbrev();
    }
  ),
  http.post(
    "/api/saksbehandling/v1/saker/:sakId/refusjon/:kravId/forhandsvarsel",
    async ({ params, request }) => {
      const forberedt = forberedMockForhandsvarsel(String(params.sakId), String(params.kravId));
      if (forberedt instanceof Response) return forberedt;
      const body: unknown = await request.json();
      if (
        !body ||
        typeof body !== "object" ||
        Array.isArray(body) ||
        !("begrunnelseArbeidsgiver" in body) ||
        typeof body.begrunnelseArbeidsgiver !== "string" ||
        !body.begrunnelseArbeidsgiver.trim() ||
        body.begrunnelseArbeidsgiver.trim().length > MAKS_BEGRUNNELSE_REFUSJON
      )
        return HttpResponse.json({ message: "Ugyldig begrunnelse" }, { status: 400 });
      const begrunnelseArbeidsgiver = body.begrunnelseArbeidsgiver.trim();
      const sendtTidspunkt = new Date().toISOString();
      const svarfrist = new Date(
        new Date(sendtTidspunkt).getTime() + 21 * 24 * 60 * 60 * 1000
      ).toISOString();
      Object.assign(forberedt.varsel, {
        id: crypto.randomUUID(),
        status: "SENDT" as const,
        begrunnelseArbeidsgiver,
        sendtTidspunkt,
        svarfrist,
        journalfoert: true,
        varslet: true,
        kanSvare: true,
        stengtArsak: null,
      });
      mockSakslogg.unshift(
        innslag(
          `forhandsvarsel-${Date.now()}`,
          sendtTidspunkt,
          "SAKSBEHANDLER",
          mockInnloggetAnsatt.navn,
          "Forhåndsvarsel om avslagsvurdering sendt"
        )
      );
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.get(SAKSBEHANDLING_REFUSJON_VEDLEGG_URL(":sakId", ":vedleggId"), ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (
      !harMockInnsending(sak.sakId, "REFUSJON") ||
      String(params.vedleggId) !== mockRefusjonsvedleggId
    ) {
      return HttpResponse.json({ message: "Fant ikke vedlegget." }, { status: 404 });
    }
    return new HttpResponse(mockPdfBytes, {
      headers: {
        "Content-Type": "application/pdf",
        "Content-Disposition": 'attachment; filename="kvittering-arbeidsterapeut.pdf"',
      },
    });
  }),
  http.get(
    SAKSBEHANDLING_REFUSJON_VURDERINGSBREV_URL(":sakId", ":kravId"),
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      const { refusjon: mockRefusjon } = mockDokumenter(sak.sakId);
      const harBrev = ["KONTROLLERT", "TIL_BESLUTNING", "GODKJENT", "AVSLATT"].includes(
        mockRefusjon.status
      );
      if (
        !harMockInnsending(sak.sakId, "REFUSJON") ||
        params.kravId !== mockRefusjon.refusjonskravId ||
        !harBrev
      )
        return HttpResponse.json({ message: "Fant ikke brevet." }, { status: 404 });
      const visning =
        new URL(request.url).searchParams.get("visning") === "forhandsvisning"
          ? "inline"
          : "attachment";
      const pdf = await fetch(bypass("/mock/eksempel.pdf")).then((r) => r.arrayBuffer());
      return new HttpResponse(pdf, {
        headers: {
          "Content-Type": "application/pdf",
          "Content-Disposition": `${visning}; filename="forelopig-vurdering-refusjon.pdf"`,
        },
      });
    }
  ),
  http.post(
    SAKSBEHANDLING_REFUSJON_VURDERING_URL(":sakId", ":kravId"),
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      const { refusjon: mockRefusjon } = mockDokumenter(sak.sakId);
      if (!mockRoller.saksbehandler || sak.saksbehandlerIdent !== mockInnloggetAnsatt.id)
        return HttpResponse.json({ kode: "IKKE_TILDELT_SAK" }, { status: 403 });
      if (
        !harMockInnsending(sak.sakId, "REFUSJON") ||
        params.kravId !== mockRefusjon.refusjonskravId
      )
        return HttpResponse.json({ message: "Fant ikke refusjonskravet" }, { status: 404 });
      if (sak.kildeTilBehandling === "ARENA" || sak.status !== "INNVILGET")
        return HttpResponse.json({ kode: "SAK_UGYLDIG_STATUS" }, { status: 409 });
      if (mockRefusjon.status !== "MOTTATT" && mockRefusjon.status !== "KONTROLLERT")
        return HttpResponse.json({ kode: "REFUSJONSKRAV_ALLEREDE_VURDERT" }, { status: 409 });
      const body: unknown = await request.json();
      if (
        !body ||
        typeof body !== "object" ||
        !("arsaker" in body) ||
        !Array.isArray(body.arsaker) ||
        body.arsaker.length === 0 ||
        new Set(body.arsaker).size !== body.arsaker.length ||
        body.arsaker.some(
          (verdi: unknown) => !REFUSJON_ÅRSAKSREKKEFØLGE.some((arsak) => arsak === verdi)
        )
      )
        return HttpResponse.json({ message: "Velg gyldige årsaker" }, { status: 400 });
      const valgteArsaker = body.arsaker;
      const arsaker = REFUSJON_ÅRSAKSREKKEFØLGE.filter((arsak) => valgteArsaker.includes(arsak));
      mockRefusjon.status = "NY_INNSENDING_KREVES";
      mockRefusjon.arsaker = arsaker;
      mockRefusjon.begrunnelse = refusjonBeskjed(arsaker);
      mockRefusjon.vurdertAvIdent = mockInnloggetAnsatt.id;
      mockRefusjon.vurdertAvNavn = mockInnloggetAnsatt.navn;
      mockRefusjon.vurdertTidspunkt = new Date().toISOString();
      const opprinneligSak = mockSaker.find((element) => element.sakId === sak.sakId);
      if (opprinneligSak?.innsendingsoppgaver) {
        opprinneligSak.innsendingsoppgaver = opprinneligSak.innsendingsoppgaver.filter(
          (oppgave) =>
            oppgave.oppgavetype !== "REFUSJON" && oppgave.oppgavetype !== "REFUSJON_RETUR"
        );
      }
      mockSakslogg.unshift(
        innslag(
          `refusjonskrav-${Date.now()}`,
          mockRefusjon.vurdertTidspunkt,
          "SAKSBEHANDLER",
          mockInnloggetAnsatt.navn,
          "Ny innsending av refusjonskrav kreves"
        )
      );
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.post<{ sakId: string; kravId: string }>(
    SAKSBEHANDLING_REFUSJON_KONTROLLERT_URL(":sakId", ":kravId"),
    ({ params }) => {
      const funnet = finnMockRefusjonskrav(params.sakId, params.kravId);
      if (funnet instanceof Response) return funnet;
      const { sak, refusjon } = funnet;
      if (!mockRoller.saksbehandler || sak.saksbehandlerIdent !== mockInnloggetAnsatt.id)
        return HttpResponse.json({ kode: "IKKE_TILDELT_SAK" }, { status: 403 });
      if (sak.kildeTilBehandling === "ARENA" || sak.status !== "INNVILGET")
        return HttpResponse.json({ kode: "SAK_UGYLDIG_STATUS" }, { status: 409 });
      if (refusjon.status !== "MOTTATT")
        return HttpResponse.json({ kode: "REFUSJONSKRAV_ALLEREDE_VURDERT" }, { status: 409 });
      const tidspunkt = new Date().toISOString();
      refusjon.status = "KONTROLLERT";
      refusjon.vurdertAvIdent = mockInnloggetAnsatt.id;
      refusjon.vurdertAvNavn = mockInnloggetAnsatt.navn;
      refusjon.vurdertTidspunkt = tidspunkt;
      mockSakslogg.unshift(
        innslag(
          `refusjonskrav-${Date.now()}`,
          tidspunkt,
          "SAKSBEHANDLER",
          mockInnloggetAnsatt.navn,
          "Refusjonskrav kontrollert"
        )
      );
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.post<{ sakId: string; kravId: string }>(
    SAKSBEHANDLING_REFUSJON_FORHANDSVISNING_URL(":sakId", ":kravId"),
    async ({ params, request }) => {
      const forberedt = await forberedMockRefusjonsvurdering(params.sakId, params.kravId, request);
      if (forberedt instanceof Response) return forberedt;
      return mockVedtaksbrev();
    }
  ),
  http.post<{ sakId: string; kravId: string }>(
    SAKSBEHANDLING_REFUSJON_FORELOPIG_VURDERING_URL(":sakId", ":kravId"),
    async ({ params, request }) => {
      const forberedt = await forberedMockRefusjonsvurdering(params.sakId, params.kravId, request);
      if (forberedt instanceof Response) return forberedt;
      const {
        sak,
        refusjon,
        utfall,
        godkjentBelopKroner,
        begrunnelseArbeidsgiver,
        forhandsvarselId,
        arbeidsgiverSvarId,
      } = forberedt;
      const tidspunkt = new Date().toISOString();
      refusjon.status = "TIL_BESLUTNING";
      refusjon.forelopigVurdering = {
        versjon: (refusjon.forelopigVurdering?.versjon ?? 0) + 1,
        utfall,
        godkjentBelopKroner,
        begrunnelseArbeidsgiver,
        forhandsvarselId,
        arbeidsgiverSvarId,
        innstiltAvIdent: mockInnloggetAnsatt.id,
        innstiltAvNavn: mockInnloggetAnsatt.navn,
        sendtTidspunkt: tidspunkt,
      };
      if (forhandsvarselId) {
        const varsel = mockForhandsvarselFor(sak.sakId, params.kravId);
        varsel.kanSvare = false;
        varsel.stengtArsak = "VURDERING_SENDT_TIL_BESLUTTER";
      }
      settInnsendingsoppgave(sak.sakId, mockRefusjonsoppgave(sak.sakId), "REFUSJON_BESLUTTER");
      mockSakslogg.unshift(
        innslag(
          `refusjonskrav-${Date.now()}`,
          tidspunkt,
          "SAKSBEHANDLER",
          mockInnloggetAnsatt.navn,
          utfall === "AVSLAA"
            ? "Foreløpig avslagsvurdering av refusjonskrav sendt til beslutter"
            : utfall === "GODKJENN_REDUSERT"
              ? "Foreløpig vurdering av refusjonskrav med redusert beløp sendt til beslutter"
              : "Foreløpig vurdering av refusjonskrav sendt til beslutter"
        )
      );
      const sendingId = String(nesteMockSendingId++);
      mockVurderingssendinger.set(sendingId, { sakId: sak.sakId, kravId: params.kravId });
      return HttpResponse.json({ sendingId }, { status: 202 });
    }
  ),
  http.get<{ sakId: string; kravId: string; sendingId: string }>(
    `${SAKSBEHANDLING_REFUSJON_FORELOPIG_VURDERING_URL(":sakId", ":kravId")}/sendinger/:sendingId`,
    ({ params }) => {
      const sak = finnSakMedTilgang(params.sakId);
      if (sak instanceof Response) return sak;
      if (!mockRoller.saksbehandler || sak.saksbehandlerIdent !== mockInnloggetAnsatt.id)
        return HttpResponse.json({ kode: "IKKE_TILDELT_SAK" }, { status: 403 });
      const sending = mockVurderingssendinger.get(params.sendingId);
      if (sending?.sakId !== params.sakId || sending.kravId !== params.kravId)
        return HttpResponse.json({ message: "Fant ikke vurderingssendingen" }, { status: 404 });
      return HttpResponse.json({ status: "LAGRET" });
    }
  ),
  http.post<{ sakId: string; kravId: string }>(
    SAKSBEHANDLING_REFUSJON_BESLUTTER_TILDELING_URL(":sakId", ":kravId"),
    ({ params }) => {
      const funnet = finnMockRefusjonskrav(params.sakId, params.kravId);
      if (funnet instanceof Response) return funnet;
      const { sak, refusjon } = funnet;
      if (!mockRoller.beslutter)
        return HttpResponse.json({ kode: "MANGLER_ROLLE" }, { status: 403 });
      if (refusjon.status !== "TIL_BESLUTNING" || !refusjon.forelopigVurdering)
        return HttpResponse.json({ kode: "REFUSJONSKRAV_ENDRET" }, { status: 409 });
      if (refusjon.forelopigVurdering.innstiltAvIdent === mockInnloggetAnsatt.id)
        return HttpResponse.json({ kode: "BESLUTTER_INHABIL" }, { status: 403 });
      refusjon.beslutterIdent = mockInnloggetAnsatt.id;
      refusjon.beslutterNavn = mockInnloggetAnsatt.navn;
      mockSakslogg.unshift(
        innslag(
          `refusjonskrav-${Date.now()}`,
          new Date().toISOString(),
          "BESLUTTER",
          mockInnloggetAnsatt.navn,
          `Refusjonskrav for ${sak.soknad.virksomhet.virksomhetsnavn} tildelt beslutter`
        )
      );
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.post<{ sakId: string; kravId: string }>(
    SAKSBEHANDLING_REFUSJON_VEDTAK_URL(":sakId", ":kravId"),
    async ({ params, request }) => {
      const funnet = finnMockRefusjonskrav(params.sakId, params.kravId);
      if (funnet instanceof Response) return funnet;
      const { sak, refusjon } = funnet;
      const hindring = refusjonsbeslutterHindring(refusjon);
      if (hindring) return hindring;
      const body = (await request.json()) as { forelopigVurderingVersjon?: unknown } | null;
      const vurdering = refusjon.forelopigVurdering!;
      if (body?.forelopigVurderingVersjon !== vurdering.versjon)
        return HttpResponse.json({ kode: "REFUSJONSVURDERING_ENDRET" }, { status: 409 });
      const tidspunkt = new Date().toISOString();
      refusjon.status = vurdering.utfall === "AVSLAA" ? "AVSLATT" : "GODKJENT";
      refusjon.vedtak = {
        forelopigVurderingVersjon: vurdering.versjon,
        utfall: vurdering.utfall,
        godkjentBelopKroner: vurdering.godkjentBelopKroner,
        fattetAvNavn: mockInnloggetAnsatt.navn,
        fattetTidspunkt: tidspunkt,
      };
      settInnsendingsoppgave(sak.sakId, "REFUSJON_BESLUTTER", null);
      mockSakslogg.unshift(
        innslag(
          `refusjonskrav-${Date.now()}`,
          tidspunkt,
          "BESLUTTER",
          mockInnloggetAnsatt.navn,
          vurdering.utfall === "AVSLAA"
            ? "Refusjonskrav avslått"
            : vurdering.utfall === "GODKJENN_REDUSERT"
              ? "Refusjonskrav godkjent med redusert beløp"
              : "Refusjonskrav godkjent"
        )
      );
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.post<{ sakId: string; kravId: string }>(
    SAKSBEHANDLING_REFUSJON_RETUR_URL(":sakId", ":kravId"),
    async ({ params, request }) => {
      const funnet = finnMockRefusjonskrav(params.sakId, params.kravId);
      if (funnet instanceof Response) return funnet;
      const { sak, refusjon } = funnet;
      const hindring = refusjonsbeslutterHindring(refusjon);
      if (hindring) return hindring;
      const body = (await request.json()) as {
        forelopigVurderingVersjon?: unknown;
        aarsaker?: unknown;
        forklaring?: unknown;
      } | null;
      const vurdering = refusjon.forelopigVurdering!;
      if (body?.forelopigVurderingVersjon !== vurdering.versjon)
        return HttpResponse.json({ kode: "REFUSJONSVURDERING_ENDRET" }, { status: 409 });
      const gyldigeArsaker: ReturArsak[] = ["FEIL_REGELFORSTAELSE", "FEIL_FAKTA", "ANNET"];
      const aarsaker = Array.isArray(body.aarsaker) ? body.aarsaker : [];
      const forklaring = typeof body.forklaring === "string" ? body.forklaring.trim() : "";
      if (
        aarsaker.length === 0 ||
        aarsaker.some((a: unknown) => !gyldigeArsaker.some((g) => g === a)) ||
        !forklaring
      )
        return HttpResponse.json({ message: "Ugyldig retur" }, { status: 400 });
      const tidspunkt = new Date().toISOString();
      refusjon.status = "KONTROLLERT";
      refusjon.sisteRetur = {
        forelopigVurderingVersjon: vurdering.versjon,
        aarsaker: gyldigeArsaker.filter((g) => aarsaker.includes(g)),
        forklaring,
        returnertAvNavn: mockInnloggetAnsatt.navn,
        tidspunkt,
      };
      settInnsendingsoppgave(sak.sakId, "REFUSJON_BESLUTTER", "REFUSJON_RETUR");
      mockSakslogg.unshift(
        innslag(
          `refusjonskrav-${Date.now()}`,
          tidspunkt,
          "BESLUTTER",
          mockInnloggetAnsatt.navn,
          "Foreløpig vurdering av refusjonskrav sendt i retur"
        )
      );
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.get(SAKSBEHANDLING_SLUTTRAPPORT_URL(":sakId"), ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (!harMockInnsending(sak.sakId, "SLUTTRAPPORT") || sak.kildeTilBehandling === "ARENA") {
      return new HttpResponse(null, { status: 204 });
    }
    return HttpResponse.json(mockDokumenter(sak.sakId).sluttrapport);
  }),
  http.post<{ sakId: string; sluttrapportId: string }, Partial<SluttrapportVurderingInput>>(
    SAKSBEHANDLING_SLUTTRAPPORT_VURDERING_URL(":sakId", ":sluttrapportId"),
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      if (!harMockInnsending(sak.sakId, "SLUTTRAPPORT")) {
        return HttpResponse.json({ message: "Fant ikke sluttrapporten." }, { status: 404 });
      }
      const mockSluttrapport = mockDokumenter(sak.sakId).sluttrapport;
      if (sak.saksbehandlerIdent !== mockInnloggetAnsatt.id) {
        return HttpResponse.json(
          { kode: "IKKE_TILDELT_SAK", begrunnelse: "Du er ikke tildelt saken." },
          { status: 403 }
        );
      }
      if (String(params.sluttrapportId) !== mockSluttrapport.sluttrapportId) {
        return HttpResponse.json({ message: "Fant ikke sluttrapporten." }, { status: 404 });
      }

      const body = await request.json().catch(() => null);
      const utfall = body?.utfall;
      const begrunnelse =
        typeof body?.begrunnelse === "string" ? body.begrunnelse.trim() : undefined;
      if (
        !body ||
        (utfall !== "BEKREFTET" && utfall !== "NY_INNSENDING_KREVES") ||
        (utfall === "NY_INNSENDING_KREVES" && (!begrunnelse || begrunnelse.length > 4000)) ||
        (utfall === "BEKREFTET" && body.begrunnelse !== undefined)
      ) {
        return HttpResponse.json(
          { message: "Ugyldig vurdering av sluttrapporten." },
          { status: 400 }
        );
      }
      if (sak.kildeTilBehandling === "ARENA") {
        return HttpResponse.json(
          { kode: "SAK_UGYLDIG_KILDE", message: "Saken behandles i Arena." },
          { status: 409 }
        );
      }
      if (mockSluttrapport.status !== "MOTTATT") {
        return HttpResponse.json(
          {
            kode: "SLUTTRAPPORT_ALLEREDE_VURDERT",
            message: "Sluttrapporten er allerede vurdert.",
          },
          { status: 409 }
        );
      }

      const vurdertTidspunkt = new Date().toISOString();
      mockSluttrapport.status = utfall;
      mockSluttrapport.vurdertAvIdent = mockInnloggetAnsatt.id;
      mockSluttrapport.vurdertAvNavn = mockInnloggetAnsatt.navn;
      mockSluttrapport.vurdertTidspunkt = vurdertTidspunkt;
      mockSluttrapport.begrunnelse =
        utfall === "NY_INNSENDING_KREVES" ? (begrunnelse ?? null) : null;
      const opprinneligSak = mockSaker.find((element) => element.sakId === sak.sakId);
      if (opprinneligSak?.innsendingsoppgaver) {
        opprinneligSak.innsendingsoppgaver = opprinneligSak.innsendingsoppgaver.filter(
          (oppgave) => oppgave.oppgavetype !== "SLUTTRAPPORT"
        );
      }
      mockSakslogg.unshift(
        innslag(
          `sluttrapport-${Date.now()}`,
          vurdertTidspunkt,
          "SAKSBEHANDLER",
          mockInnloggetAnsatt.navn,
          utfall === "BEKREFTET" ? "Sluttrapport bekreftet" : "Ny innsending av sluttrapport kreves"
        )
      );
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.get(SAKSBEHANDLING_SLUTTRAPPORT_FIL_URL(":sakId"), ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (!harMockInnsending(sak.sakId, "SLUTTRAPPORT") || sak.kildeTilBehandling === "ARENA") {
      return HttpResponse.json({ message: "Fant ikke sluttrapporten." }, { status: 404 });
    }
    return new HttpResponse(mockPdfBytes, {
      headers: {
        "Content-Type": "application/pdf",
        "Content-Disposition": 'inline; filename="sluttrapport-ekspertbistand.pdf"',
      },
    });
  }),
  http.get("/api/saksbehandling/v1/saker/:sakId/vilkarsvurdering", ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    // Arena-saker har ingen vilkår (spec 2c).
    if (sak.kildeTilBehandling === "ARENA") return HttpResponse.json([]);
    return HttpResponse.json(hentVilkårsvurdering(sak.sakId));
  }),
  http.get("/api/saksbehandling/v1/saker/:sakId/logg", () =>
    HttpResponse.json<SaksloggResponse>({ innslag: mockSakslogg })
  ),
  http.get(SAKSBEHANDLING_SAKSNOTATER_URL(":sakId"), ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (sak.kildeTilBehandling === "ARENA") {
      return HttpResponse.json<SaksnotaterResponse>({ notater: [] });
    }
    return HttpResponse.json<SaksnotaterResponse>({
      notater: mockSaksnotater.get(sak.sakId) ?? [],
    });
  }),
  http.post<{ sakId: string }, { tekst?: string }>(
    SAKSBEHANDLING_SAKSNOTATER_URL(":sakId"),
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      const feil = saksnotatSkrivefeil(sak);
      if (feil) return feil;
      const tekst = (await request.json()).tekst?.trim() ?? "";
      const tekstfeil = saksnotatTekstfeil(tekst);
      if (tekstfeil) return tekstfeil;

      const notat: Saksnotat = {
        notatId: crypto.randomUUID(),
        tekst,
        skrevetAvIdent: mockInnloggetAnsatt.id,
        skrevetAvNavn: mockInnloggetAnsatt.navn,
        skrevetAvRolle: "SAKSBEHANDLER",
        opprettet: new Date().toISOString(),
        endret: null,
      };
      mockSaksnotater.set(sak.sakId, [notat, ...(mockSaksnotater.get(sak.sakId) ?? [])]);
      loggSaksnotat("Notat opprettet");
      return HttpResponse.json({ notatId: notat.notatId }, { status: 202 });
    }
  ),
  http.put<{ sakId: string; notatId: string }, { tekst?: string }>(
    SAKSBEHANDLING_SAKSNOTAT_URL(":sakId", ":notatId"),
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      const feil = saksnotatSkrivefeil(sak);
      if (feil) return feil;
      const notat = finnEgetSaksnotat(sak.sakId, String(params.notatId));
      if (notat instanceof Response) return notat;
      const tekst = (await request.json()).tekst?.trim() ?? "";
      const tekstfeil = saksnotatTekstfeil(tekst);
      if (tekstfeil) return tekstfeil;

      notat.tekst = tekst;
      notat.endret = new Date().toISOString();
      loggSaksnotat("Notat endret");
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.delete(SAKSBEHANDLING_SAKSNOTAT_URL(":sakId", ":notatId"), ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    const feil = saksnotatSkrivefeil(sak);
    if (feil) return feil;
    const notat = finnEgetSaksnotat(sak.sakId, String(params.notatId));
    if (notat instanceof Response) return notat;

    mockSaksnotater.set(
      sak.sakId,
      (mockSaksnotater.get(sak.sakId) ?? []).filter((n) => n.notatId !== notat.notatId)
    );
    loggSaksnotat("Notat slettet");
    return new HttpResponse(null, { status: 202 });
  }),
  http.patch<
    { sakId: string },
    { vilkar?: string; godkjent?: boolean | null; notat?: string | null }
  >("/api/saksbehandling/v1/saker/:sakId/vilkarsvurdering", async ({ params, request }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;

    if (sak.saksbehandlerIdent !== mockInnloggetAnsatt.id) {
      return HttpResponse.json(
        { kode: "IKKE_TILDELT_SAK", begrunnelse: "Du er ikke tildelt saken" },
        { status: 403 }
      );
    }

    const body = await request.json().catch(() => null);
    const vilkar = body?.vilkar;
    const godkjent = body?.godkjent;
    if (typeof vilkar !== "string" || !(godkjent === null || typeof godkjent === "boolean")) {
      return HttpResponse.json({ message: "ugyldig vilkårsvurdering" }, { status: 400 });
    }
    const feil = ugyldigInput(body);
    if (feil) return feil;
    if (sak.kildeTilBehandling === "ARENA") {
      return HttpResponse.json({ message: "fant ikke vilkår på saken" }, { status: 404 });
    }
    if (sak.status !== "UNDER_BEHANDLING") {
      return HttpResponse.json({ message: "Saken er ikke under behandling" }, { status: 409 });
    }

    const oppdatert: VilkarsvurderingDTO = {
      vilkar: vilkar as VilkarId,
      godkjent,
      notat: body?.notat?.trim() || null,
      vurdertAvIdent: mockInnloggetAnsatt.id,
      vurdertTidspunkt: new Date().toISOString(),
    };

    vilkårStore.set(
      sak.sakId,
      hentVilkårsvurdering(sak.sakId).map((v) => (v.vilkar === oppdatert.vilkar ? oppdatert : v))
    );

    return new HttpResponse(null, { status: 202 });
  }),
  http.get(SAKSBEHANDLING_FORELOPIG_VEDTAK_OPPSETT_URL, () =>
    HttpResponse.json<ForelopigVedtakOppsett>(mockOppsett)
  ),
  http.post(
    SAKSBEHANDLING_FORELOPIG_VEDTAK_FORHANDSVISNING_URL(":sakId"),
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      if (!erMottaker(new URL(request.url).searchParams.get("mottaker"))) {
        return HttpResponse.json({ message: "Ukjent mottaker" }, { status: 400 });
      }
      if (sak.kildeTilBehandling === "ARENA") {
        return HttpResponse.json(
          { kode: "SAK_UGYLDIG_KILDE", message: "Saken behandles i Arena" },
          { status: 409 }
        );
      }
      if (sak.saksbehandlerIdent !== mockInnloggetAnsatt.id) {
        return HttpResponse.json(
          { kode: "IKKE_TILDELT_SAK", begrunnelse: "Du er ikke tildelt saken" },
          { status: 403 }
        );
      }
      const feil = ugyldigInput(await request.json().catch(() => null));
      if (feil) return feil;
      return mockVedtaksbrev();
    }
  ),
  http.get(SAKSBEHANDLING_FORELOPIG_VEDTAK_BREV_URL(":sakId", ":mottaker"), ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (!erMottaker(String(params.mottaker))) {
      return HttpResponse.json({ message: "Ukjent mottaker" }, { status: 400 });
    }
    return mockVedtaksbrev();
  }),
  http.post<{ sakId: string }, Partial<ForelopigVedtakInput>>(
    "/api/saksbehandling/v1/saker/:sakId/forelopig-vedtak",
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      if (sak.kildeTilBehandling === "ARENA") {
        return HttpResponse.json(
          { kode: "SAK_UGYLDIG_KILDE", message: "Saken behandles i Arena" },
          { status: 409 }
        );
      }
      if (sak.saksbehandlerIdent !== mockInnloggetAnsatt.id) {
        return HttpResponse.json(
          { kode: "IKKE_TILDELT_SAK", begrunnelse: "Du er ikke tildelt saken" },
          { status: 403 }
        );
      }

      const body = await request.json().catch(() => null);
      const ugyldig = () => HttpResponse.json({ message: "ugyldig input" }, { status: 400 });
      const feil = ugyldigInput(body);
      if (feil) return feil;
      const utfall = body?.utfall;
      if (
        !body ||
        !utfall ||
        !(["INNVILGE", "INNVILGE_REDUSERT", "AVSLAA"] as ForelopigUtfall[]).includes(utfall) ||
        !body.begrunnelseDeltaker?.trim()
      ) {
        return ugyldig();
      }
      const fra = body.tiltaksperiodeFra ?? null;
      const til = body.tiltaksperiodeTil ?? null;
      const sats = fra ? gjeldendeMaksSats(MOCK_MAKS_SATSER, fra) : undefined;
      if (utfall === "AVSLAA") {
        if (
          fra ||
          til ||
          body.innvilgetBelop != null ||
          !body.begrunnelseArbeidsgiver?.trim() ||
          body.kostnadssted != null
        ) {
          return ugyldig();
        }
      } else {
        if (!fra || !til || fra > til || fra.slice(0, 4) !== til.slice(0, 4) || !sats) {
          return ugyldig();
        }
        if (!finnKostnadssted(body.kostnadssted)) return ugyldig();
        if (
          !mockOppsett.kostnadsstedKanVelges &&
          body.kostnadssted !== foreslattKostnadssted(sak.behandlendeEnhet)
        ) {
          return ugyldig();
        }
        const belop = body.innvilgetBelop;
        if (utfall === "INNVILGE" && (belop != null || body.begrunnelseArbeidsgiver != null)) {
          return ugyldig();
        }
        if (
          utfall === "INNVILGE_REDUSERT" &&
          (typeof belop !== "number" ||
            belop <= 0 ||
            belop > sats.belop ||
            !body.begrunnelseArbeidsgiver?.trim())
        ) {
          return ugyldig();
        }
      }

      if (sak.status !== "UNDER_BEHANDLING") {
        return HttpResponse.json(
          { kode: "SAK_UGYLDIG_STATUS", message: "Saken er ikke under behandling" },
          { status: 409 }
        );
      }
      if (hentVilkårsvurdering(sak.sakId).some((v) => v.godkjent == null)) {
        return HttpResponse.json(
          { kode: "VILKAR_IKKE_VURDERT", message: "Alle vilkår må være vurdert" },
          { status: 409 }
        );
      }
      const soknadssum = tolkSoknadssum(estimertKostnad(sak.sakId));
      if (utfall !== "AVSLAA" && soknadssum === null) {
        return HttpResponse.json(
          { kode: "UGYLDIG_SOKNADSSUM", message: "Søknadssummen er ikke et gyldig beløp" },
          { status: 409 }
        );
      }
      if (utfall === "INNVILGE" && sats && soknadssum !== null && soknadssum > sats.belop) {
        return HttpResponse.json(
          { kode: "BELOP_OVER_SATS", message: "Søknadssummen er høyere enn maks sats" },
          { status: 409 }
        );
      }
      if (
        utfall === "INNVILGE_REDUSERT" &&
        soknadssum !== null &&
        (body.innvilgetBelop ?? 0) >= soknadssum
      ) {
        return ugyldig();
      }

      const mockSak = mockSaker.find((s) => s.sakId === sak.sakId)!;
      mockSak.status = "TIL_BESLUTNING";
      forelopigVedtakStore.set(sak.sakId, {
        versjon: (forelopigVedtakStore.get(sak.sakId)?.versjon ?? 0) + 1,
        utfall,
        innvilgetBelop: utfall === "INNVILGE" ? soknadssum : (body.innvilgetBelop ?? null),
        tiltaksperiodeFra: fra,
        tiltaksperiodeTil: til,
        begrunnelseDeltaker: body.begrunnelseDeltaker.trim(),
        begrunnelseArbeidsgiver: body.begrunnelseArbeidsgiver?.trim() ?? null,
        ...(body.kostnadssted ? mockKostnadssted(body.kostnadssted) : UTEN_KOSTNADSSTED),
        innstiltAvIdent: mockInnloggetAnsatt.id,
        sendtTidspunkt: new Date().toISOString(),
      });
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.post(
    SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_FORHANDSVISNING_URL(":sakId"),
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      if (!erMottaker(new URL(request.url).searchParams.get("mottaker"))) {
        return HttpResponse.json({ message: "Ukjent mottaker" }, { status: 400 });
      }
      const feil = avsluttUtenVedtakFeil(sak, await request.json().catch(() => null), false);
      return feil ?? mockVedtaksbrev();
    }
  ),
  http.get(SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_BREV_URL(":sakId", ":mottaker"), ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (!erMottaker(String(params.mottaker))) {
      return HttpResponse.json({ message: "Ukjent mottaker" }, { status: 400 });
    }
    if (!avsluttUtenVedtakStore.has(sak.sakId)) return new HttpResponse(null, { status: 404 });
    return mockVedtaksbrev();
  }),
  http.post(SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_URL(":sakId"), async ({ params, request }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    const body = await request.json().catch(() => null);
    const feil = avsluttUtenVedtakFeil(sak, body);
    if (feil) return feil;
    const input = body as Pick<AvsluttUtenVedtak, "arsak" | "tekstDeltaker" | "tekstArbeidsgiver">;

    const mockSak = mockSaker.find((s) => s.sakId === sak.sakId)!;
    mockSak.status = input.arsak;
    mockSak.soknad.status = input.arsak === "SOKNAD_TRUKKET" ? "trukket" : "avvist";
    avsluttUtenVedtakStore.set(sak.sakId, {
      arsak: input.arsak,
      tekstDeltaker: input.tekstDeltaker.trim(),
      tekstArbeidsgiver: input.tekstArbeidsgiver.trim(),
      avsluttetAvNavn: mockInnloggetAnsatt.navn,
      tidspunkt: new Date().toISOString(),
    });
    return new HttpResponse(null, { status: 202 });
  }),
  http.post("/api/saksbehandling/v1/saker/:sakId/tildeling", ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (rolleForOppgave(sak.oppgavetype) !== "saksbehandler") {
      return HttpResponse.json(
        {
          kode: "SAK_UGYLDIG_STATUS",
          message: `Saken kan ikke tildeles med status ${sak.status}`,
        },
        { status: 409 }
      );
    }

    const mockSak = mockSaker.find((s) => s.sakId === sak.sakId)!;
    mockSak.saksbehandlerIdent = mockInnloggetAnsatt.id;
    mockSak.saksbehandlerNavn = mockInnloggetAnsatt.navn;
    if (mockSak.status === "OPPRETTET") mockSak.status = "UNDER_BEHANDLING";
    return new HttpResponse(null, { status: 202 });
  }),
  http.post("/api/saksbehandling/v1/saker/:sakId/tildeling/beslutter", ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    switch (beslutterTildelingHindring(sak)) {
      case "MANGLER_ROLLE":
        return HttpResponse.json(
          { kode: "MANGLER_ROLLE", begrunnelse: "krever rolle beslutter" },
          { status: 403 }
        );
      case "UGYLDIG_STATUS":
        return HttpResponse.json(
          {
            kode: "SAK_UGYLDIG_STATUS",
            message: `Saken kan ikke tildeles beslutter med status ${sak.status}`,
          },
          { status: 409 }
        );
      case "INHABIL":
        return HttpResponse.json(
          {
            kode: "BESLUTTER_INHABIL",
            begrunnelse: "Du sendte det foreløpige vedtaket og kan ikke være beslutter på saken",
          },
          { status: 403 }
        );
      case "HAR_SAKEN_ALLEREDE":
        return new HttpResponse(null, { status: 202 });
    }

    const mockSak = mockSaker.find((s) => s.sakId === sak.sakId)!;
    mockSak.beslutterIdent = mockInnloggetAnsatt.id;
    mockSak.beslutterNavn = mockInnloggetAnsatt.navn;
    return new HttpResponse(null, { status: 202 });
  }),
  http.delete("/api/saksbehandling/v1/saker/:sakId/tildeling", ({ params }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    if (sak.saksbehandlerIdent !== mockInnloggetAnsatt.id) {
      return HttpResponse.json(
        { kode: "IKKE_TILDELT_SAK", begrunnelse: "Du er ikke tildelt saken" },
        { status: 403 }
      );
    }

    const mockSak = mockSaker.find((s) => s.sakId === sak.sakId)!;
    mockSak.saksbehandlerIdent = null;
    mockSak.saksbehandlerNavn = null;
    return new HttpResponse(null, { status: 202 });
  }),
  http.post<{ sakId: string }, { forelopigVedtakVersjon?: unknown }>(
    SAKSBEHANDLING_VEDTAK_URL(":sakId"),
    async ({ params, request }) => {
      const sak = finnSakMedTilgang(String(params.sakId));
      if (sak instanceof Response) return sak;
      const body = await request.json().catch(() => null);
      const avvist = beslutningAvvist(sak, body?.forelopigVedtakVersjon, true);
      if (avvist) return avvist;

      const forelopig = forelopigVedtakStore.get(sak.sakId)!;
      const utfall = forelopig.utfall === "AVSLAA" ? "AVSLATT" : "INNVILGET";
      const mockSak = mockSaker.find((s) => s.sakId === sak.sakId)!;
      mockSak.status = utfall;
      mockSak.soknad.status = utfall === "AVSLATT" ? "avslatt" : "godkjent";
      vedtakStore.set(sak.sakId, {
        utfall,
        forelopigVedtakVersjon: forelopig.versjon,
        fattetAvNavn: mockInnloggetAnsatt.navn,
        fattetTidspunkt: new Date().toISOString(),
      });
      return new HttpResponse(null, { status: 202 });
    }
  ),
  http.post<
    { sakId: string },
    { forelopigVedtakVersjon?: unknown; aarsaker?: unknown; forklaring?: unknown }
  >(SAKSBEHANDLING_RETUR_URL(":sakId"), async ({ params, request }) => {
    const sak = finnSakMedTilgang(String(params.sakId));
    if (sak instanceof Response) return sak;
    const body = await request.json().catch(() => null);
    const feil = ugyldigInput(body);
    if (feil) return feil;
    const aarsaker = body?.aarsaker;
    const forklaring = typeof body?.forklaring === "string" ? body.forklaring.trim() : "";
    if (
      !Array.isArray(aarsaker) ||
      aarsaker.length === 0 ||
      !aarsaker.every((a) => RETUR_ARSAKER.includes(a as ReturArsak)) ||
      !forklaring ||
      forklaring.length > 1000
    ) {
      return HttpResponse.json({ message: "ugyldig retur" }, { status: 400 });
    }
    const avvist = beslutningAvvist(sak, body?.forelopigVedtakVersjon, false);
    if (avvist) return avvist;

    const mockSak = mockSaker.find((s) => s.sakId === sak.sakId)!;
    mockSak.status = "UNDER_BEHANDLING";
    returStore.set(sak.sakId, {
      forelopigVedtakVersjon: forelopigVedtakStore.get(sak.sakId)!.versjon,
      aarsaker: [...new Set(aarsaker as ReturArsak[])],
      forklaring,
      returnertAvNavn: mockInnloggetAnsatt.navn,
      tidspunkt: new Date().toISOString(),
    });
    return new HttpResponse(null, { status: 202 });
  }),
];

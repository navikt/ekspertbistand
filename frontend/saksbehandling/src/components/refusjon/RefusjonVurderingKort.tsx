import { useKontonummer } from "../../hooks/useKontonummer";
import type { RefusjonStatusDto, Refusjonsutfall } from "../../hooks/useRefusjon";
import type { SakDetaljer } from "../../hooks/useSak";
import { formatKroner } from "../../utils/belop";
import { formatKontonummer } from "../../utils/formatNummer";
import type { Rad } from "../forelopigVedtak/forelopigVedtak";
import VurderingKort from "../forelopigVedtak/VurderingKort";

type Props = {
  sak: SakDetaljer;
  refusjon: RefusjonStatusDto;
  tittelNivå: "h2" | "h3";
  forslag?: {
    utfall: Refusjonsutfall;
    godkjentBelopKroner: number | null;
    begrunnelseArbeidsgiver?: string | null;
  };
};

export const refusjonÅUtbetale = (refusjon: RefusjonStatusDto): number | null => {
  const utfall = refusjon.vedtak?.utfall ?? refusjon.forelopigVurdering?.utfall;
  if (utfall === "AVSLAA") return null;
  return (
    refusjon.vedtak?.godkjentBelopKroner ??
    refusjon.forelopigVurdering?.godkjentBelopKroner ??
    refusjon.belopKroner
  );
};

export default function RefusjonVurderingKort({ sak, refusjon, tittelNivå, forslag }: Props) {
  const utfall = forslag?.utfall ?? refusjon.vedtak?.utfall ?? refusjon.forelopigVurdering?.utfall;
  const redusert = utfall === "GODKJENN_REDUSERT";
  const avslatt = utfall === "AVSLAA";
  const godkjentBelop = forslag ? forslag.godkjentBelopKroner : refusjonÅUtbetale(refusjon);
  const begrunnelse =
    forslag?.begrunnelseArbeidsgiver ??
    refusjon.vedtak?.begrunnelseArbeidsgiver ??
    refusjon.forelopigVurdering?.begrunnelseArbeidsgiver;
  const orgnr = sak.soknad.virksomhet.virksomhetsnummer;
  const oppslag = useKontonummer(!avslatt && !refusjon.kontonummer ? orgnr : null);
  const kontonummer = refusjon.kontonummer ?? oppslag.kontonummer;
  const kontotekst = kontonummer
    ? formatKontonummer(kontonummer)
    : oppslag.isLoading
      ? "Henter kontonummer …"
      : oppslag.error
        ? "Kunne ikke hente kontonummer"
        : "Ikke registrert";
  const tilskudd = refusjon.innvilgetBelopKroner ?? sak.forelopigVedtak?.innvilgetBelop ?? null;

  const rader: Rad[] = [
    ...(tilskudd !== null ? [{ label: "Tilskudd", verdi: formatKroner(tilskudd) }] : []),
    ...(redusert || avslatt
      ? [{ label: "Beløp i refusjonskravet", verdi: formatKroner(refusjon.belopKroner) }]
      : []),
    ...(!avslatt
      ? [
          {
            label: redusert ? "Korrigert beløp" : "Refusjon å utbetale",
            verdi: godkjentBelop === null ? "Ikke oppgitt" : formatKroner(godkjentBelop),
          },
          { label: "Kontonummer", verdi: kontotekst },
        ]
      : []),
    ...(avslatt ? [{ label: "Begrunnelse for avslag", verdi: begrunnelse || "Ikke oppgitt" }] : []),
    { label: "Deltaker", verdi: sak.soknad.ansatt.navn },
    { label: "Arbeidsgiver", verdi: sak.soknad.virksomhet.virksomhetsnavn },
  ];

  return (
    <VurderingKort
      utfall={avslatt ? "AVSLAA" : redusert ? "INNVILGE_REDUSERT" : "INNVILGE"}
      tittel={
        avslatt
          ? "Vurdering - avslå refusjonskrav"
          : redusert
            ? "Vurdering - godkjenn med redusert beløp"
            : "Vurdering - godkjenn refusjonskrav"
      }
      tittelNivå={tittelNivå}
      rader={rader}
    />
  );
}

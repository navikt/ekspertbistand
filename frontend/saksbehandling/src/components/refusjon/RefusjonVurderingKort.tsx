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
  forslag?: { utfall: Refusjonsutfall; godkjentBelopKroner: number | null };
};

export const refusjonÅUtbetale = (refusjon: RefusjonStatusDto) =>
  refusjon.vedtak?.godkjentBelopKroner ??
  refusjon.forelopigVurdering?.godkjentBelopKroner ??
  refusjon.belopKroner;

export default function RefusjonVurderingKort({ sak, refusjon, tittelNivå, forslag }: Props) {
  const redusert =
    (forslag?.utfall ?? refusjon.vedtak?.utfall ?? refusjon.forelopigVurdering?.utfall) ===
    "GODKJENN_REDUSERT";
  const godkjentBelop = forslag ? forslag.godkjentBelopKroner : refusjonÅUtbetale(refusjon);
  const orgnr = sak.soknad.virksomhet.virksomhetsnummer;
  const oppslag = useKontonummer(refusjon.kontonummer ? null : orgnr);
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
    ...(redusert
      ? [{ label: "Beløp i refusjonskravet", verdi: formatKroner(refusjon.belopKroner) }]
      : []),
    {
      label: redusert ? "Korrigert beløp" : "Refusjon å utbetale",
      verdi: godkjentBelop === null ? "Ikke oppgitt" : formatKroner(godkjentBelop),
    },
    { label: "Kontonummer", verdi: kontotekst },
    { label: "Deltaker", verdi: sak.soknad.ansatt.navn },
    { label: "Arbeidsgiver", verdi: sak.soknad.virksomhet.virksomhetsnavn },
  ];

  return (
    <VurderingKort
      utfall={redusert ? "INNVILGE_REDUSERT" : "INNVILGE"}
      tittel={
        redusert ? "Vurdering - godkjenn med redusert beløp" : "Vurdering - godkjenn refusjonskrav"
      }
      tittelNivå={tittelNivå}
      rader={rader}
    />
  );
}

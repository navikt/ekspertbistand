import { useKontonummer } from "../../hooks/useKontonummer";
import type { RefusjonStatusDto } from "../../hooks/useRefusjon";
import type { SakDetaljer } from "../../hooks/useSak";
import { formatKroner } from "../../utils/belop";
import { formatKontonummer } from "../../utils/formatNummer";
import type { Rad } from "../forelopigVedtak/forelopigVedtak";
import VurderingKort from "../forelopigVedtak/VurderingKort";

type Props = {
  sak: SakDetaljer;
  refusjon: RefusjonStatusDto;
  tittelNivå: "h2" | "h3";
};

/** Godkjent beløp er alltid kravets beløp til redusert beløp er bygd. */
export const refusjonÅUtbetale = (refusjon: RefusjonStatusDto) =>
  refusjon.vedtak?.godkjentBelopKroner ??
  refusjon.forelopigVurdering?.godkjentBelopKroner ??
  refusjon.belopKroner;

export default function RefusjonVurderingKort({ sak, refusjon, tittelNivå }: Props) {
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
    { label: "Refusjon å utbetale", verdi: formatKroner(refusjonÅUtbetale(refusjon)) },
    { label: "Kontonummer", verdi: kontotekst },
    { label: "Deltaker", verdi: sak.soknad.ansatt.navn },
    { label: "Arbeidsgiver", verdi: sak.soknad.virksomhet.virksomhetsnavn },
  ];

  return (
    <VurderingKort
      utfall="INNVILGE"
      tittel="Vurdering - godkjenn refusjonskrav"
      tittelNivå={tittelNivå}
      rader={rader}
    />
  );
}

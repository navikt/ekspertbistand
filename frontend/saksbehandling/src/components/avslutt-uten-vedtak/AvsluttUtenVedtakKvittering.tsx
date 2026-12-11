import type { AvsluttUtenVedtakArsak, SakDetaljer } from "../../hooks/useSak";
import { Kvitteringsvisning } from "../forelopigVedtak/ForelopigVedtakKvittering";
import { AVSLUTT_UTEN_VEDTAK_TEKSTER } from "./avsluttUtenVedtak";

export default function AvsluttUtenVedtakKvittering({
  sak,
  arsak,
}: {
  sak: SakDetaljer;
  arsak: AvsluttUtenVedtakArsak;
}) {
  const tekster = AVSLUTT_UTEN_VEDTAK_TEKSTER[arsak];
  return (
    <Kvitteringsvisning
      tittel={tekster.kvitteringTittel}
      tekst={tekster.kvitteringTekst}
      rader={[
        { label: "Beslutning", verdi: tekster.beslutning },
        { label: "Arbeidsgiver", verdi: sak.soknad.virksomhet.virksomhetsnavn },
        { label: "Deltakere", verdi: sak.soknad.ansatt.navn },
      ]}
    />
  );
}

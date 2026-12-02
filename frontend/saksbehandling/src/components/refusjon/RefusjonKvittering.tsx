import type { SakDetaljer } from "../../hooks/useSak";
import type { Refusjonsutfall } from "../../hooks/useRefusjon";
import { Kvitteringsvisning } from "../forelopigVedtak/ForelopigVedtakKvittering";

export default function RefusjonKvittering({
  sak,
  utfall,
}: {
  sak: SakDetaljer;
  utfall: Refusjonsutfall;
}) {
  return (
    <Kvitteringsvisning
      tittel="Refusjonskrav - foreløpig vurdering sendt til beslutter"
      tekst="Refusjonskravet er sendt til beslutter for godkjenning."
      rader={[
        {
          label: "Vurdering",
          verdi:
            utfall === "GODKJENN_REDUSERT"
              ? "Godkjenn med redusert beløp"
              : "Godkjenn refusjonskrav",
        },
        { label: "Arbeidsgiver", verdi: sak.soknad.virksomhet.virksomhetsnavn },
        { label: "Deltakere", verdi: sak.soknad.ansatt.navn },
      ]}
    />
  );
}

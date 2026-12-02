import { PdfForhandsvisning } from "../pdf";
import { SAKSBEHANDLING_REFUSJON_VURDERINGSBREV_URL } from "../../utils/constants";
import { refusjonsbrevFilnavn } from "../../hooks/useRefusjon";

type Props = {
  sakId: string;
  refusjonskravId: string;
  versjon: number | null;
  fattet: boolean;
};

export default function RefusjonVurderingsbrev({ sakId, refusjonskravId, versjon, fattet }: Props) {
  return (
    <PdfForhandsvisning
      bredde={360}
      fil={{
        url: `${SAKSBEHANDLING_REFUSJON_VURDERINGSBREV_URL(sakId, refusjonskravId)}?visning=forhandsvisning&versjon=${versjon ?? "utkast"}&fattet=${fattet}`,
        filnavn: refusjonsbrevFilnavn(fattet),
      }}
    />
  );
}

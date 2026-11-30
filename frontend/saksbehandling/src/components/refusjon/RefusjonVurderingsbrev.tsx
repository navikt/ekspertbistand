import { PdfForhandsvisning } from "../pdf";
import { SAKSBEHANDLING_REFUSJON_VURDERINGSBREV_URL } from "../../utils/constants";

type Props = {
  sakId: string;
  refusjonskravId: string;
};

export default function RefusjonVurderingsbrev({ sakId, refusjonskravId }: Props) {
  return (
    <PdfForhandsvisning
      bredde={360}
      fil={{
        url: `${SAKSBEHANDLING_REFUSJON_VURDERINGSBREV_URL(sakId, refusjonskravId)}?visning=forhandsvisning`,
        filnavn: "Foreløpig vurdering - refusjon",
      }}
    />
  );
}

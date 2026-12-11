import {
  type AvsluttUtenVedtakInput,
  useAvsluttUtenVedtakBrevForhandsvisning,
  useLagredeAvsluttUtenVedtakBrev,
} from "../../hooks/useAvsluttUtenVedtak";
import { Brev } from "../forelopigVedtak/Vedtaksbrev";

type Props =
  | { modus: "lagret"; sakId: string }
  | { modus: "forhandsvisning"; sakId: string; input: AvsluttUtenVedtakInput };

export default function AvsluttUtenVedtakBrev(props: Props) {
  return props.modus === "lagret" ? (
    <LagredeBrev sakId={props.sakId} />
  ) : (
    <ForhandsvisteBrev sakId={props.sakId} input={props.input} />
  );
}

function LagredeBrev({ sakId }: { sakId: string }) {
  return <Brev {...useLagredeAvsluttUtenVedtakBrev(sakId)} />;
}

function ForhandsvisteBrev({ sakId, input }: { sakId: string; input: AvsluttUtenVedtakInput }) {
  return <Brev {...useAvsluttUtenVedtakBrevForhandsvisning(sakId, input)} />;
}

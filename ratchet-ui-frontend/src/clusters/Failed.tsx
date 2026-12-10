import { describeFailure } from "../components/ErrorState/failure";
import { Notice } from "../components/Notice/Notice";

/** Why a call failed, under the form that made it: the problem's title and detail, announced. */
export function Failed({ error }: { error: unknown }) {
    const failure = describeFailure(error);
    return (
        <Notice tone="danger" title={failure.title} live>
            {failure.detail}
        </Notice>
    );
}

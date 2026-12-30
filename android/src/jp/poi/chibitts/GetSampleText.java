package jp.poi.chibitts;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

public class GetSampleText extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent result = new Intent();
        result.putExtra("sampleText", getString(R.string.sample_text));
        setResult(RESULT_OK, result);
        finish();
    }
}

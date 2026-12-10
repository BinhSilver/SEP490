package com.jlas.conjugation;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VerbPracticeReviewPoolTest {
    private VerbPracticeProgress row(String verb,String form,boolean needsReview){
        var row=new VerbPracticeProgress();row.setVerbId(verb);row.setFormCode(form);row.setNeedsReview(needsReview);return row;
    }
    @Test void groupsOnlyUnresolvedReviewItemsByCurrentVerbLevelGroupAndForm(){
        var verbs=List.of(new VerbCatalog.Verb("kaku","書く","かく","viết",1,"N5"),new VerbCatalog.Verb("yomu","読む","よむ","đọc",1,"N5"),new VerbCatalog.Verb("taberu","食べる","たべる","ăn",2,"N4"));
        var result=VerbPracticeService.reviewPool(List.of(row("kaku","TE",true),row("yomu","TE",true),row("taberu","NAI",true),row("kaku","NAKATTA",false)),verbs);
        assertEquals(2,result.size());
        assertTrue(result.contains(new VerbPracticeService.ReviewPool("N5",1,VerbEngine.Form.TE,2)));
        assertTrue(result.contains(new VerbPracticeService.ReviewPool("N4",2,VerbEngine.Form.NAI,1)));
    }
    @Test void removedVerbsInvalidFormsAndUnsupportedCombinationsCannotEnableReview(){
        var verbs=List.of(new VerbCatalog.Verb("aru","ある","ある","có",1,"N5"));
        assertTrue(VerbPracticeService.reviewPool(List.of(row("removed","TE",true),row("aru","INVALID",true),row("aru","POTENTIAL",true),row("aru","TE",false)),verbs).isEmpty());
    }
}

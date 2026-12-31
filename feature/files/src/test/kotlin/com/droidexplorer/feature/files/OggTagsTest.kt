package com.droidexplorer.feature.files

import java.io.File
import java.util.Base64
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Real small files made with ffmpeg: an Opus file (titled "Old", genre Rock) and a Vorbis file (artist Bob). */
class OggTagsTest {
    private val opusB64 =
        "T2dnUwACAAAAAAAAAACbSJdxAAAAAAU9+RYBE09wdXNIZWFkAQE4AYC7AAAAAABPZ2dTAAAAAAAAAAAAAJtIl3EBAAAA+hAPlAFZ" +
        "T3B1c1RhZ3MNAAAATGF2ZjYwLjE2LjEwMQMAAAAdAAAAZW5jb2Rlcj1MYXZjNjAuMzEuMTAyIGxpYm9wdXMJAAAAdGl0bGU9T2xk" +
        "CgAAAGdlbnJlPVJvY2tPZ2dTAACAuwAAAAAAAJtIl3ECAAAARCVdODP/LaSuqq2sqq2trq6rrqyusKywr7CwrLCur6+rr66vr6yx" +
        "r6+wrLCvsbCtsLCxsa6xsLH4tK/KquW1sKYcsXrp/jrQBoVRTOkpAc+XdPSATVsLShPmD/V/8YDWsME2qCsl/WY19kXjCWQSLd0+" +
        "Zti74YdH0OWEKn03FA1V78ZNVqo33Ce5dQ3U60jmojvPO1+3HCkX/4K2zV/3bTZ0IbHURspBp3YD0DqjH6PxRvwcRdBQSeKy5dUy" +
        "cbx2I4T3AcjC9J+VjT5f+UBpP0yzWhl4jvAetgV4m4mW1w/Zs9rUogP2W5Xt9+dDyIc+jAErKIc+lLMvAuYKN6pEoUN17vTKcjMy" +
        "OpUMZgVzIrvM3Uoniy9HT9qJmFE3EEg+y1/0XnFHW61nsAzZTVajHwjErp+QXnljt5fdzVh/xJlD0sUOLnw3zTfglFsgW823PxVI" +
        "m1aEUHnPJzhK0dMwoBLbA234sXKaajN9b53Ybdf7xfPZMesp6ObUpVzP87nJJ6Uy2LXOPqYK126M+71/m4GYM6vM76h8yztTg0ea" +
        "frQFTD9gqAB8sa2aAJllBzXhTFjQa8c+aN89vf/bOMnIZaZlW29N/V2Kje5RjQtsn7/drD/cpRV9INQ32sWuk1aYida97uni9ONZ" +
        "8yIKUvlqWkfc5IJHP8HS5jgryQTvX7j9lw2ZqQodrviwTc8qEiL2vqwgGWymhGo3exoNPnLaVz4wMZH6xDgxMTiW2hXFTK9Yp0W3" +
        "QC02ruz/PPPSyrbM2z2IXTQlg2HFwVcx+TSFH78wtMfK+VOJmcYRn/Wyn+uIhZpqo4M22W48QmawU5u2TXAMMoNTxI+Ctlk8KvYV" +
        "hJ/0SYNlJ+A3PPUKyGFg7MtPJkbQyeSCQJcIVLccHkC1VfKHsHBnBJBcbjij9uP7mO0XRBzPrvitbcGiLsQfPYSWxYOynMA+Lczj" +
        "fpl45KZXH3TzSr/TSRsP951P8wM2ZQ1Bh0BWH523KLwRzOM5IFi6PLQX8XyLZ/T/uU9kjkiNAFOLgvuWkRkUHUPY63fI2q55hZ/z" +
        "RnNpts2Dx9bgA7JOQsvcr0qB+LwF8mtuELtlPYxt8PrGUSG8WS9/wejSY2dGFOoS+iRnV5GScyv71Tn2bv7cz0/7YCxTLhBT8C2u" +
        "+K/qdE+NreIy0vNjbS7N7m2jxG5M6SdyyWTWPIo3bB52WfjvfG22r6ig951wgv9RrddIJ1k6orazmPqlZ9V0DwF7rfGewrcAJgTJ" +
        "fbli9nPrFzRUNM3H4hfHFkXjrnL9OIOGz81FXeUVsWvKWVVaBhQl2et/Ww2pBH55WLQLm7kOoLlBHR1HYhmrLx8Txu/7/tpVZ92s" +
        "MTWE3y00Hoy+u+uuR+2qWFlQiey+1674rWkHNbk7q7bCimgqtnPHoUbH3KaDjGZoMS85rPEXuHp1vQkiYAV5ypsBOThrdn+fsAwA" +
        "Zw+xhbomPd2+Z09TwNgVo3ZoHH6i9h7VqM5ggkquiT8Bu/dlMUD9kLBGBfoZv1W3eEZD75oJ84sdukfUKhBBEi2LkT/QZteENfqG" +
        "awtiHKW5qLNF8+pqdsdRQ8glB5WUsmS6vy0Dxb7MZbgW2UolZ2qhkdS20oOu+KyqEBccQdLllJZ/1Lj+ee/bWmpkMbT+B9XJMBSU" +
        "3iYeLj91Kt6aXrKXJlwUonRcmkP7/9NzYd4VSzxB6CBl1rVMwrU+ad2KUqR6owXAHfsJE5H6yojg45ZbDmF6JhD/aDVaCw8qe+ug" +
        "ttA58X5u43viTGoeF5E9d0lsx9obAqNUIyW0l7IfnXxY1+NOrad8ba6CTtTt23dU3GfyEeJHJ+6YsQLUJ8bIka74sE3PKhIi9r6s" +
        "IBlspoRqPgQASfhNg/Q3BVKPeauC1NyVXmvW2QaxB1TfaJc5JXkuaGKnPpJ8LG+AVFqS6xFgbdaFhVz1cxEjkSYDh805B4mpyvn+" +
        "uJ1j1teoLIf8Z7NtltMazv2Fk/+H/oCqa/R1CfxgC3qPCxSYNlJ+A3WX/Cgwvlz/wVkREBk8kEgTBA6W44PIFyROUPYODOCSCzgt" +
        "V5yi81P7vN6zRH/JrvitbcGiNF47rF4d7gs0Jx+WxcXLdFqVVvIDsTUlk+QNV8wucANQHmVOnHpZAXtednwJ4XDY9ef79dimykM8" +
        "uYjuu19n2JX24wY38XpLTf4ZREaMNiNJC0UhSvKbY2TP80Z7mK05G1MzsIRNBF+oRFjcUoYX7jlkoPazPNpuVmJfCzaOxjuQ8kw6" +
        "G0GrFyviOfKELq+kRmMk5Nf71Tn2bv8671h7GDDTLhBT8C2u+K/qdE+NsKZr7uIMoi6AcEHLjHlQQlQin7qzeHx9DKI9uHU/J1Il" +
        "kFb6qfZnjTsFwbUUe3L29L1d/sbJxag8Ti36FdHE2+IF9/4WDtOE8/D1/0brQ44LfGM2fcn8V+G4zuzk9WE95R7XY6LK5pRyqvPM" +
        "Lsuz1v69Tmp9wZQaE41yHTTxTOxqIMhaRnY+J6UvUf7aVWfbjEqVhN8tNB6MvrsdlmBtslxZUInsvtmu+K1pBzW5O6u2wopoKrZz" +
        "qxApHXBCpcJnadYUfmFI1v/3psTjyq7BvVrqicu6MPOwXE/jwqgi2QTt9OL6rjDrXOdtDwXz4nq8w38YLWIl19NSJ3mJEh9Z5QP2" +
        "Qr80ah7AUKvf4w+Q1EBzQV4IWweaFniVWtwGLi6tj/U03Nh0Y3DTy99hbFVASon4qKydTKuvA5BKDyspZMuJvloHi32YCkkZmUom" +
        "R+qhkdS20oOu+KyqEBccQepn4zp/1Lj+ee/baOdtG54QI2i0iC7xaFV5wXZDP++XTKboi2hf2RAHXEhlogdEmiKgh7cGG41X6NXv" +
        "71Vjw2IJeTVjvCx8zNYL9ayojg44mMLpvFlsOYXuGbWs6rsVauA7ZIkX8eD+YWEG9o1oUbLUhi2/T8iJX3/NOvMLQkOB419o6eoj" +
        "Tq2nZVGugk7Umdt3VNxn8hHyj6f2lKEC1CfGyJGu+LBNzyop2as7c3Kvw7VRizkm5mmfYgSP8r+lCNxw9MHJ2hhgPL91SQph6DDp" +
        "dc8OMmPsX2SYGQ1M4Y8C0ikZ3kECq/JE18W7moWjUc/5hfOaDre2rZSrkE4eIzFubbLZCTvaJimNZ373sZtAQzdaCMicjLsSYl6d" +
        "oH3LrYPY3ltgCyfOXXNU2REQ+3yQSd/u0Jbjg8gXJE6gNg4M4JILOCxXWrL25jO83rNEf8eu+K1twaI0XjusXh3uCzQnH5bFxc6E" +
        "lJVW8gOxNSWT5A1XzC5wA1AeZU6cenMN9BQINBqgzMwS3GLiNOuOkPDPklrsiOfJSgZDr6Xm4WrKpg0B9/6a6nAC2yvKSoEqvWQ5" +
        "5Mq8dNmFy2bawAc8GhZqUNNrMHaYpz+A+6aGnG9lzqSxfyQ30VPFmjy3zIuVnURzDqEvpEZjJOTX+9U59m7/bw9Y+xARUy4QU/At" +
        "rviv6nRPja3iMtLzY20uze5to8M+u2pfcslk1jyKN2wedln4jaXttq+ooV9NyI/ZC5JgOEb/3ZPH7Ck9MG2im0jQKpfQb/v1ufON" +
        "J6pz0waRHinhlfpIfSHY8Quz1lfu8DZjoFSR7yj8n13ZlfK5nFeeQXGvoZOA1cIU20RseT3POQ0lN9EgmlT2WkZwPieNr1HSGVVn" +
        "24xKlYZfLTQejL67my5P7bJYWVCJ7L7ZrvitaQc1uTurtsKKaCq2c44YVkP+OKRVQGoFYD5ecAgUP6oa6nMVFyCjYCcR9Js4sKXD" +
        "ve/6qMt09m8nYr4X8riPE2E98Lb8WjH7S6+xlPI8crW7AQswV1n5JCQeyFfg2EkNLips8WfYlYgTgJIdlVBGLPY7yVgFcnNJZnIT" +
        "1p/9nccbKmxVVzlLoVUoTRHb/KuunGRGDyspZMuJvloHi32YCkkZmUouQ+yhkdS20oWu+KyqEBiN8Lr47pK2FgJ2adJ0PKESE28J" +
        "5xwMoL1dlPv1Gk8Tid/TJDYQnT08x/AMFfGtZR4RpsIqiAnsgBMrbwCMayLNSCpVErcOOcP3Swa9wZwLYLGXREA8wkGruizYUItw" +
        "uVb1v2BN/g/wCCocFbBa/njwZgo1ZcCCXlpEjKtFPhXPA8lvvXnnxae1a4yLjvaEcRYTWYBFHy8zLWzl7FOn9bUgu9QnxsiRrviw" +
        "Tc8qEiL2vqwgGWymhGo+ENHF3EXfq123XJtXOAuWP217MvC/hHtwGwNwwRRHCqh9SQI/buu22wRSRdZ9wGZ5Y99JVmPcdB2P9UmC" +
        "ExJc37ApqUWINXIFayNgWHHzbA8aKp2sfhYARYLAI6kJrBEkFd55qbF0C3bXzuH7LsBqFxQDKziSUpKoOh2KbJ+3jttIUz0Etxwe" +
        "QLkicoewcGcGhRxXWsHa8fW87rNEf8eu+K1twaI0XfYetvzxWw1WFSWLawLR+tPRQ5wC1WC1ph1lHaRRZzo94zVVCkoDLur/ERtz" +
        "0EWM6attLaDBw21jpuuyMtLSrGEY07e1Nikms00eRI3RifDKN1bWbgagqB8YsePEzyRjcOzksJTD5xWLILbtWmKc8YzpeA/WcKV4" +
        "E15SXTViPBEvrCjy79iQ+xcqfSSvDqEvokZ8J+TX+9sk4D6vbw9Q9xA00y4QU/Atrviv6nRPjbClwaw43wPqToRXvG3Aa6tcrlZT" +
        "eZk/bxhPhvylpV5KRv9KzvVI9gfEdzMg+TWD6UEBlgf3rKh30TmUuT8O3Dp8XcquUFxVScaGxWjoBlMNO9sBQGPTNHjGap/whsIj" +
        "TGcZ08ZERVKOMjaCn1u9tksrlIxfjJ8wVh/CiJ3kGsNJNBzNj0+e3xHxPG15+EcKpF7cQ2OsJvRtW3owXpObLmBvs1DJUInsvtmu" +
        "+K1pBzW5O6u2wopoKrZzjhhWQ0nqZFVAagVgPl5wCBQ/qhrqcxUXIKNgJxH0mzn+ekjF2tlZjnRTrHS3kfYuNfMCFqEXoymTR1Ep" +
        "L2sohUV6kVD80MApPc+6TffcNCFsB4cKfBw4lD3GJ18lPMLwddgMMpUiVIr22+D5047KJpWxk7lhBK5l9Wk9U866/POki68CZEYP" +
        "Kylky4m+WgeLfZgKS8R5Zi5D7OGR1LbSg674rKoQGFduYwbB44qEY8M8dTwY6yd2d8/bOYj2vwVVtGv2vtOB3x3sG3rfRRPRgMWt" +
        "bcTVdXvw/GOFfIh/o0ahWavCUSNMVEjXsLAoJttnZa8Xi5+MBnZGQD0SupDzCQj+CrRb3hhYeq3r5goCGRioLe4FuEqaKpm4cCCS" +
        "U5FMMQianREdAhE6ni7jE2NZ0/uO+4RxFj2dgETxrzMtbOXsU6w1lI671CfGyJGu+LBNzyop2as7c3Kvw7VRizkm5mmfXei0j5W5" +
        "CPeH5b/+hvdbyWeNYyI+un5VTN38stu2efORvToBfYzadS2xRzOc7YA0Q68ADY6O1jm81BF097OlG8yuQRWIHHmuX6LKKI2a3F7L" +
        "pfu7CLBXyU/v8l8WcQ2/wBUW2JB81Kb5c3mFwkfJWVDgsXLmwXVr37eO21utEPS3HB5AuSJyh7BwZwaFHFdasftkPbzeM0R/x674" +
        "rW3BojRd9a9vze4LNCcflsU0ukvHfLP+p1WCo0dBvt1hbXUMgy1+maBr5bf09yLKugz9OT//5w2I+1tFEVzG9OtA/QcHLP+o8Z3g" +
        "TlArNQ1NMwatKN76VHJXmcpb1wunMIx56xTrTgccgOeKxZZbdqhRnBu1K/zF4GkidrhfkrhLbAf6rm8AHbcoOKuMTn0krwQur6RG" +
        "fCfk1/vVOfZu/28PWHcRNFMuD1PwLa74r+p0T42wpcGsON8D6k6EV7xtwGurXEG9vOk0vpKbolk3xCLo4AMhLA70togqtwB/tEQ/" +
        "7dPFlwlkgBlj7dmf+bQFLWY4AUPtE1wonVV75SqkdDimKzOoBohmjxlSOmBQ2ERSK6LPdFU5WrsPPUX//d7bKMcyBNWeaja2kZht" +
        "gJ1FDZdDWQczY9gmat4Z3jYpd0hlVZ9uMSpWEny2rb0ZfpObLmDvqlFLUInsvtmu+K1pBzW5PIyNquZeIfrqQHV3CnKosSnsqHZX" +
        "ogugDiAThTud2vd4ZdYe4w4aia8uPNOAyMkD41RGiVXQpHE+vSeLKgO216ywv8+jKuFoaXVryi+Q75NZP20FodLd46L5zVRPap3T" +
        "58Q02T0s4SnFiDUoBh8Dhi+NRLevPknZ0yCDzMa7aX8Miu7GU1X5+e/XXTqE+r8rKWTLib5aB4t9mApLxHlmLkPsoZHYttKFrvis" +
        "qhAW5wLWONrzgy6aRgb42qXZ9nBckWMZB/hnnFq54owQZ3pBWisvTyZTkBERtK9rwJ3RUwjZz2XCtCHfLYyy7BNnrX594p9pvDLV" +
        "0eLkWIomqcCxl0SqgqC6o21XUh602DyGoFQFRcBx2W+kyVkOkUnIAuxJm3NPXMjmuwxEBqdEbJKESi+Xcw2f5On9x3yPENATWYBE" +
        "8a8zLWzl7FOsNZiPAtQnxsiRrviwTc8qKdmrSz0Y7zQoH1+FVfNh6Tbi5iGViXsVswYiaOjQnBitJs67+JK561teCQlAC+Ktcvrp" +
        "2mzZl12HdS0ccG/ftiXcxCKVHVrSTfvhog4p29PYO9tZIWVrbiMUSHJ6uepkC5fF1jroDz5Kf+P6TonwxjbWjdZZLRakvD9TsN8M" +
        "58Dh+ZQmwB7r37eO2GRNEPS3HB5AuSJyh7BwZwSQXFdawttkPZzes0R/x674rKe1nO9LqwlHa4mCVTbTCpsYj0gRJS1b4+hhmeqo" +
        "dCMF+N/lMkJ7RvNfFvRayq+1TpBTX4BuAZgcB85EhP1qnGfpv67CiZaAC6bjgcIYFD3VjhjwwMslqbKmS0EE3+H2KcaquBwGiJxb" +
        "wCgphNugsQlnD9f+Lii/hfB2OKZeaZmgCBnYbP52DwR6HZJPhB9Ji0H+l9IjMZJzK/vVOeAu/28PWHbRFFMuD1Jfra74r+p0T42w" +
        "pmwmBtsBOV2AqQh17j34yxc7sJ+rRmVQ2tbLpFT6zpieFDRFmth32Kjmk9Eo8FyJ6IMds4ihe2HDdQONNApo+158PkWQblswVOaN" +
        "Ph4IzyT4Kn03hidaDlmPTsQJYg1JBV2hvcCrOY9WXe3L7xz5qQDVyVD7zfyM1mtgSozhuzAZsvZRlgsMzxsUuhHCqRe3ENjrCT5a" +
        "aD0ZfpObLlh/6nTJUInsvtmu+K1pBzW3Egk9DtWbQNJObqWIpT8xl16QDQeY1NHkB68aAa7hnaAoLcpVp/mcxVa2uYQeIuRV+Rxq" +
        "sC5wwYb0jl35q5BBCFT2EeCERA1NqDM3B4lJF1/YK1gBIM/I5D59kemNX93LDwkGEbJYVFs+O0BhADhkGNRAgBf9pwXI5v9S7LY/" +
        "5hLIIyAbgWr8/PPrrwJkRg8p8WTLib5aB4t9mApLxHmD9kP+4ZHYttKFrvisqhAYV25jBsHjioRjwzx1PBjrJ3Z3z9s5iPa/BVW0" +
        "ayAupe3KrEUPJxHSeuSGaDgeD4gv7ZfG7cG+FsiwDu+5R2OArU3uhthVXOeX3hC3l/BE7avwwiuHmNvhzDAB53VG8lIOFBm2PFK6" +
        "mYYafAd+0X865TTZ5L+LDTtAizCCV2geB1TupGtg0dzWH+Tp/cd9wjDQPZ2ARPGvMy1s5exTqDyUnLqUJ8bIka74sE3PKlPwYQEZ" +
        "59JCYTezdmMf45XaeoD4k6Nxy/UG1enxpsE45Ju7zwS6bJcKbx6P/2tHy8xsUYFaERQUyjuHob6yqZkCSRRSjgH0j4NBjauPj2Qq" +
        "Usr8Ih9q0Gf80Td7LRFoNGnydnNEplj9+bUG9N6JjF0bErHbdI0NaKkwbuJovyHC8FCavJeDZ1LpwTG1U0hdEOS3HBm7OSJ1AbBw" +
        "ZwaFHFdawdtijZzes0R/x674rW3BoNrf5R9iaTJhBU+Cv7qA6rh2K/3wJJ92B0tQtb2GDKJ3aK3Qt7ycgASNl1sEI6CT+mol+Vb2" +
        "l3+XGvkwSMHcXH3RXysNv4/SPLWg2IqWpNEDFJfs5HLOhtrlLvSrre4qNQtMJ+oKCkJQ02/dU87RewoGw6or6Rqjh83ElyVptbGs" +
        "y5J12Dx4sKVxPmZ9JK8ELq+kbXwn5Nf71TngPq9vD1j3EPRjLg9T8C2u+K/qdE+Nuuz2MUAtAZnu5oNKWkgpq18JCYuDYOPPvBTO" +
        "k/mEOb2qeOL7jbQaD6wMQwZqTEk0HC0gS39s+9ARZCv4FaF7ZgoxuSXggprqqKLEVFLR9xhv7jfvR5c1aDn50RKuJYg2+ScIxwVd" +
        "X8XajXffg6Ujhh0BoDUeKQckK63VjbrvDweoEs0ZaQ155342KXQjhVWfbiGx1hJ8tq29GX6Tmy5aAfF0uVCJ7L7ZrvitaQc23KKM" +
        "MvSaP9jYqfQgsG6YLyFhKmsx2jP65wl2S4ylUf4FAwiKdBJbhPwyDnGN9on83Z/DDj8G3FMV6kSysCXSef51EeZAHOtrKLAMYO1N" +
        "HeNK7SlIBjFtm0Ra/6nR6Y1f3kVkrdj68J+aef31UBhA1Er3xfhyIf9pmzpUdILSbxKPdNBHdxekdRD89K3PDN0EDyspZMuJvloH" +
        "i32YCkng2WHuaI7hkdS20oWu+KyqEBbnAozxHhUi+x21PJoZHbZxoM09i0/mML0T9Xi4/xQ1mtNtkWg2Y1B9wMrtzR1lmIIau+Fp" +
        "7bs7tK2NXzxFZmZ1n7UUiLjLAJpL6Scawwimex0i99OgjHWbIWrt/usZjNhc+Af7X3UNpEZsJRa9GObYUqW3ZyNWgyMA4ggIIHhi" +
        "TBeRPqBRDcc/ydP7jvul8RYTWYBFHy8zLWzl7FOofJCcwpQnxsiRrviwTc8qU4fVRVa14aubU+WUxhXFrKZDlGUPqgQGBQ0IbpAD" +
        "k10CypZdQO2mr+J3hwS78paemCwYDSShI4y0amYMvwDZ8fbh1pbUINFnefyJREmm6t5xcngEtMZ/yBYfzezAK/sqnE4lJI9D1exg" +
        "uICeCPdLRsasdtMipNsk8dUbDf9PYortq6lpVDdSuqExvMNbrRDwNxwZuzk68oewcGcGhRxXWo/b4oyc7rNEf8eu+KyntZxan5U7" +
        "cXFyMhx7zPxMRenbsvRjiBDLkAzVkni4X1GJFhypc8YYcZXJNcMZPKzsUJadZV+UtnBNznrnWDKZpg8YMd0fYaQFti5tJIanb8Ix" +
        "AN0QnLO1SVb3Ir+ATZzf3bIzUwv+boKJX8BFuZvHh6L3bENgD1ryWSZDefzh2uBhtiqJ0EFJ+W5Kkzx9E0leCF0vpOx8J+TX+9U5" +
        "4D6vbw9hdw/4Yy4QUl+trviv6nRPjbrs9nMav1Sp5FiRuVSAXiRQcrvhPWcHS7bN1ItHJXLi36sRM0/jxilL8oSUultDnQv0gDYF" +
        "iAvJqAX3EBM0/sdWEJM/o/0Njf9vN7h0kilTBqlEiPU64KGVdQmutNFR0GhvTGY533H6zeKVdxQCrDh+ZFKpmnZ5YCQog5OJ6298" +
        "YaemeRraQGhwzPGxS7P9uqme3ENjrCT0bVt6MF6Tmy5SAbJwu1CJ7L7ZrvitaQc23KKMMvSaP9jYqfQgsG6YLyFhKmsx2jP65wl2" +
        "S4ylUf4FAwiKdBJbhPwyEIEp9on83Z/DDj8G3FQoAIm6sCXSgHfFkmzgH+g8oS5m93xhDaNUPTYYBjI0e0RazHSHx90P7jij3LTr" +
        "R3f5tP32sBhA1Er3xfqtK3sKNTrsdEbtdcaB2rBHdxezOvz89K3PDN0EDyspZMuJvloHi32YCkng2YHuSI7hkdS20oOu+KyqEBhX" +
        "bmMGweOKhGPDPHa4zzdoe5RlfscT0S9VS9S1ddJbmKCiiXa0h1wKLfSQcGianxVr2MMrl6fnKe9QqFK1uk/FF12TNlSnL8N9Jxws" +
        "2fxFvp0z2DUi+um5hdhwjq2WxRh90LVc9WT1CfPtcPU8gzQXV/OUxybmrPwIH4D2WS1B5J7EbRbcCRuOf5E/e477hHEWPZ2ARR8v" +
        "My1s5exTqL2UjPqUJ8bIka74sE3PKil4C9PugCzVqWkM+NuRdvEias0MZEji3iJ6IOsaTPeZhxYnggMCcs/P5wci6U4SGTli98hI" +
        "/2/o0HzHzeZQfqEyIk3OGXT3SYLbQvKGfLKJMCvNZm68VRUdHsU0+88KD4o04bk8MbnhouDJEomErGccnKJMWg1ySzu+JvZz000e" +
        "2ozczw/F1brhebzCU70ScDcFYbs5OvKHsHBnBoUcV1qO39J8nN6zRH/HrvitbcGooV2upKuxrbGoS5627Wk86CfJQcpTaE1NVJYi" +
        "rtMurVjagqUZN8yuF12+Q/KEQ+HucX8WVblygbAxSM3kZK6pdHYNSXRhtgoqGUIz8+z7cGrT/iW/4kdtUZTVJATzE9tgxko/YUIE" +
        "OCj9UMwh1UIVhoxcjosq1OOwFp/D4Q54BSoNVE6KTidnw+FtJ2UTSV4dQl9J2PhPya/3tknAfV7eHrPuLffiLg9T8C2u+K/qdE+N" +
        "uuz2MUAtAZnu5oNKWkh6zTDQsakcqQdeMYya80goIihualiAeZzokXdcdYErU7o8Q2h85r4phKGFgcaldgKyyCMObrB5sJGf7tFJ" +
        "t+RzDyulBy42YG+Kj7Nk1NyyOkYNqcIyqnKLiFnU1Rl3FH5qQj9E1Ji5q91kCL1Wx/GJ1XcCBa03Xmq1AMew9BFLoRwqkWfyhsdY" +
        "TejatnRgvSc2XLQC5KJ20Gnsvtmu+K1pBzYv5UX1xtxVKbCaqNCLWjbjOPGttVNnBWE1FxuRxJ+PNVOrCyc9QXgTjq1UJpNx+nc2" +
        "QQfBcMr5WsHRsf91fZN5d01TS6zeX3Qw9Q9HAjsHS7nXEUxvAoFVtEWsx0uOvpt4Y4o95060WvzzOo/3yXu4nyS/UW4LsC/pELDB" +
        "gxnqFkkJSgpV7efla/Qij666c3QVfPspZMuJvloHi32YCkvEeR34aOzhkdS20oWu+KyqEBgmer1W5uIbE6faQ99iHsCdd6Mp7lEr" +
        "f7CslkctYGnQ+B8v3h2+tyE/eji3EQRBi9erY/xCMzLjnJLKpvRshH4BqqVTE45Mx7Lhrl+iYNSMz2dqXMcYcI6tlsIiqYCw4XCj" +
        "BnxwJZPUBpv502D1sJdCYzN60+dAY/4xK0u1wO2xAWn17tNQDe8zfh5MZOFG2OQvP9LSdqTO27hn8hHyj6z9T+66kCfGyJGu+LBN" +
        "zyoriz3SBVIZP15ljl6UV/avsyYw/oFXZqBBhGOa22KU/7SW9Tx7y1uSiVExMjFPTlDLdclYB9nNB8aGKF5k58oLUEdMnjATlHOO" +
        "jFtf1Ze2lLQafxxXICHbp1nlcxxfkrcqY+YwcjU83J4YSiY1BwlpXzzDDFLj/MKF6G5m9Ni8J+DajcrPFO3V6+F5vdZSzRJwNwVh" +
        "uzk68oewcGcGhRxXWn7j4rSc7rNEf8eu+K1twaihXa6yTbLQm/fXNTs36//7cFOBI3ZdgRJgPmJT4jQ+91gsA+EyisNj3wYx6Gy1" +
        "E9QyUmicoG3PRasZ4VSdXDXELHHA61Hhtb7qY3vr2kzidrrDA1V1C23IWfCXIcPsVjaEAXjcXdD1Lt0usNOx7hbRgNa2620R1OwF" +
        "J/D4Y2HSwaEDSwoW5NWtxqQgQo7Erw6hL6TsfCfk1/vVOeA+r28PYWcO23EuEFPwLa74r+p0T4267PZzGr9UqeRYkblUgF4kUHK7" +
        "4T1nB0u2zdSLRyVy4t+rpXI148YpTMd/YWF1/d6Qiw0qE+baODIxfWbfpHEiwkjk4rhxOrXam5nkPICTu4f7rTeGS+ysZdL6joIq" +
        "Sx9QeBdwob2d7WpV3Fpvz2jhqQqoEaRLLriSaglJiJ14611eO6gONRncsMy/EUuzjPqpntxDY6wm9G1bOjBek5suWhFyTLtIiey+" +
        "2a5PZ2dTAAS4vAAAAAAAAJtIl3EDAAAAxlDO7wL/P/i1N5rk1dTVcQNvbrf9kovOS2WCzZyBL9a9B8UWHFGlAkQR0d37zElTCuJf" +
        "zWqwlRgoTgmYIpl9Y2odIQcxHgjNME9v0/fTOy2bCN2ncKgiSSybfoQ8ibhrwoKFKoJ7N/WAMNJH6KEREcZ6YxvQZLnIdF8ZF9BC" +
        "zq4GJ1Zdb0TzQoNVYvYRxW5suz77h7AlNE5roclUCFdIEY5a3ynEj7SVGk4etgTJyABsAj438INQ3iKdgG8LoyE+cRT8gAAAAAAA" +
        "AAAAAAAAAAAAAAAAAAAAAAAAqAicD9ltR2VHtao8n2Uqy0a/QAkK7GWft6nEqQM0LRKGRuojH/NSGMvW2BqRZ1rCLI9oGbz9I7IA" +
        "eUcTgnrsDEnGtwquPPLuO5jiG/Gd0ftP9wJfPbT1EJRLs9NYc6SS3Y4iiob2eNRgrQ==" +
        ""
    private val vorbisB64 =
        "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" +
        "V5Z13TNN2RZV1bZNVbV1V5Z1XbZt3Zc0zTQ1UVRVTRRV11RV2zZV1bY1UXRdUVVlWVRVWXZdWddVV9Z9TRRV1VNN2RVVVZZV2dVl" +
        "VZZ1X3RV3VZd2ddVWdZ929aFX9Z9wqiqum7Krq6rsqz7si77uu3rlEnTTFMTRVXVRFFVTVe1bVN1bVsTRdcVVdWWRVN1ZVWWfV91" +
        "ZdnXRNF1RVWVZVFVZVmVZV13ZVe3RVXVbVV2fd90XV2XdV1YZlv3hdN1dV2VZd9XZVn3ZV3H1nXf90zTtk3X1XXTVXXf1nXlmW3b" +
        "+EVV1XVVloVflWXf14XheW7dF55RVXXdlF1fV2VZF25fN9q+bjyvbWPbPrKvIwxHvrAsXds2ur5NmHXd6BtD4TeGNNO0bdNVdd10" +
        "XV+Xdd1o67pQVFVdV2XZ91VX9n1b94Xh9n3fGFXX91VZFobVlp1h932l7guVVbaF39Z155htXVh+4+j8vjJ0dVto67qxzL6uPLtx" +
        "dIY+AgAABhwAAAJMKAOFhqwIAOIEABiEnENMQYgUgxBCSCmEkFLEGITMOSkZc1JCKamFUlKLGIOQOSYlc05KKKGlUEpLoYTWQimx" +
        "hVJabK3VmlqLNYTSWiiltVBKi6mlGltrNUaMQcick5I5J6WU0loopbXMOSqdg5Q6CCmllFosKcVYOSclg45KByGlkkpMJaUYQyqx" +
        "lZRiLCnF2FpsucWYcyilxZJKbCWlWFtMObYYc44Yg5A5JyVzTkoopbVSUmuVc1I6CCllDkoqKcVYSkoxc05KByGlDkJKJaUYU0qx" +
        "hVJiKynVWEpqscWYc0sx1lBSiyWlGEtKMbYYc26x5dZBaC2kEmMoJcYWY66ttRpDKbGVlGIsKdUWY629xZhzKCXGkkqNJaVYW425" +
        "xhhzTrHlmlqsucXYa2259Zpz0Km1WlNMubYYc465BVlz7r2D0FoopcVQSoyttVpbjDmHUmIrKdVYSoq1xZhza7H2UEqMJaVYS0o1" +
        "thhrjjX2mlqrtcWYa2qx5ppz7zHm2FNrNbcYa06x5Vpz7r3m1mMBAAADDgAAASaUgUJDVgIAUQAABCFKMQahQYgx56Q0CDHmnJSK" +
        "MecgpFIx5hyEUjLnIJSSUuYchFJSCqWkklJroZRSUmqtAACAAgcAgAAbNCUWByg0ZCUAkAoAYHAcy/I8UTRV2XYsyfNE0TRV1bYd" +
        "y/I8UTRNVbVty/NE0TRV1XV13fI8UTRVVXVdXfdEUTVV1XVlWfc9UTRVVXVdWfZ901RV1XVlWbaFXzRVV3VdWZZl31hd1XVlWbZ1" +
        "WxhW1XVdWZZtWzeGW9d13feFYTk6t27ruu/7wvE7xwAA8AQHAKACG1ZHOCkaCyw0ZCUAkAEAQBiDkEFIIYMQUkghpRBSSgkAABhw" +
        "AAAIMKEMFBqyEgCIAgAACJFSSimNlFJKKaWRUkoppZQSQgghhBBCCCGEEEIIIYQQQgghhBBCCCGEEEIIIYQQQggFAPhPOAD4P9ig" +
        "KbE4QKEhKwGAcAAAwBilmHIMOgkpNYw5BqGUlFJqrWGMMQilpNRaS5VzEEpJqbXYYqycg1BSSq3FGmMHIaXWWqyx1po7CCmlFmus" +
        "OdgcSmktxlhzzr33kFJrMdZac++9l9ZirDXn3IMQwrQUY6659uB77ym2WmvNPfgghFCx1Vpz8EEIIYSLMffcg/A9CCFcjDnnHoTw" +
        "wQdhAAB3gwMARIKNM6wknRWOBhcashIACAkAIBBiijHnnIMQQgiRUow55xyEEEIoJVKKMeecgw5CCCVkjDnnHIQQQiillIwx55yD" +
        "EEIJpZSSOecchBBCKKWUUjLnoIMQQgmllFJK5xyEEEIIpZRSSumggxBCCaWUUkopIYQQQgmllFJKKSWEEEIJpZRSSimlhBBKKKWU" +
        "UkoppZQQQimllFJKKaWUEkIopZRSSimllJJCKaWUUkoppZRSUiillFJKKaWUUkoJpZRSSimllJRSSQUAABw4AAAEGEEnGVUWYaMJ" +
        "Fx6AQkNWAgBAAAAUxFZTiZ1BzDFnqSEIMaipQkophjFDyiCmKVMKIYUhc4ohAqHFVkvFAAAAEAQACAgJADBAUDADAAwOED4HQSdA" +
        "cLQBAAhCZIZINCwEhweVABExFQAkJijkAkCFxUXaxQV0GeCCLu46EEIQghDE4gAKSMDBCTc88YYn3OAEnaJSBwEAAAAAcAAADwAA" +
        "xwUQEdEcRobGBkeHxwdISAAAAAAAyADABwDAIQJERDSHkaGxwdHh8QESEgAAAAAAAAAAAAQEBAAAAAAAAgAAAAQET2dnUwAERKwA" +
        "AAAAAACguD5oAgAAALoRMuItHzwnJSUlJSUlJScnJSclJSUmJSklJycmKCcpJSclJSYmKSclJiclJyUlKTiDXN2rOqu6sP9aAgQQ" +
        "AMCM2i22N998880wDMMwDMN6AJrYPQdv0p5bXAVmIkAqAAAAAAAAAAAAAAD6/WCfzgHRtRdc8J+jDnv80gwX7NGtW7c/fMubb548" +
        "blQAAN7YvVhXKfOIMDF2/K1gOgAAAABgAAAAAAAAAL7OBgAAg4fneQEAE97YvahXKf0WZcDO/Q1MBwAAAAAAAAAAAAAAMGcRAIAE" +
        "M11JXQDe2L2oVyn9FmXAzv0KpgMAAAAAAAAAAAAAAPjxDQAATL5QHgMA3ti9WFcp82FtwsmtCqYDAAAAAAAAAAAAAADI6icAAMgL" +
        "j9cBAN7YvVhXKfOwMjFO/JlgOgAAAAAAAAAAAAAAgK/bAABgUPDeDQDe2L1YNynzFmnCzP0JpgMAAAAAAAAAAAAAANgeBQAARP/e" +
        "ST8A3ti9WFcp8xZpwok/G5gOAAAAAAAAAAAAAADgeiMAAMhqdWYAAN7YvVhXKfNmYcKJvxNMBwAAAAAAAAAAAAAAcL0JAABki+tJ" +
        "DwDe2L1YVynzsDIxTvyZYDoAAACAAAAAAAAAAABsjxMAAOL1rB4ANADe2N2qNyn9FmnAjD8TTAcAAAAADAAAAAAAAMDXWwEAwOBA" +
        "84YAYALe2L1YVynzFmXCjj8VTAcAAAAAAAAAAAAAABDVCwBAgjAodAEA3ti9qFcp/YgyMHb8mWA6AAAAgAAAAAAAAAAAvH8GAACT" +
        "p5XpB8AE3ti9WDcp82Zpwok/E0wHAAAAAAAAAAAAAAAwZ54AAOD0GesBAN7YvVg3KfMWacKMPxuYDgAAAAAAAAAAAAAA4LkzAACo" +
        "jNHnHQDe2L1YNynzFmHCjD8TTAcAAAAAAAAAAAAAAPDcCQAAVDwN9wEA3ti9WFcp8xZpwok/E0wHAAAAAAAAAAAAAABwnVkAAID5" +
        "71v0AwDe2L1YVynzZmXCyf0JpgMAAAAAAAAAAAAAAHh/DQAA2iO/pgAA3ti9KFcp7bDSME5ubWA6AAUAAAIMAAAAAAAAQFYvAQBA" +
        "vntSAYAGoAPe2L2oVyn9FmXAzv0JpgMAAAAAAAAAAAAAAPj6CAAAFl9I4wAA3ti9qFcp/Yg0MHb8mWA6AAAAgAAAAAAAAAAAbE8E" +
        "ACAhMlCvDYAJ3ti9WFcp87A0MU78mWA6AAAAAGAAAAAAAAAA3u8GAADt6/dMAwA63ti9WFcp84gwMU78mWA6AAAAAAAAAAAAAACA" +
        "680TAACyRz5uAADe2L1YNynzZmnCiT8bmA4AAAAgAAAAAAAAAABPDxMAAGqPfWAAAAUA3ti9qFcp/QgDY8ffCaYDAAAAAAYAAAAA" +
        "AADg6+0AAMBg2w9PAKAD3ti9qFcp/YgyMHbuTzAdAAAAQIABAAAAAAAAmLMIAECCuf652gDoACbe2L1YNynzZm3Cyf0CpgMAAAAA" +
        "AAAAAAAAAPjxBQAIMJkdFQAA3ti9qDcp/RZlwMz9CaYDAAAAAAYAAAAAAACgfdYEAADn9q+1AEAH3ti9WDcp8xZlwow/E0wHAAAA" +
        "AAAAAAAAAADwdQcAABjMftoDAN7YvVhXKfMWYcKOPxNMBwAAAAAAAAAAAAAA8PQgAAAg+upOgwDe2L1YVynzFmnCiT8bmA4AAAAA" +
        "AAAAAAAAAOB6MwAAkB1rjwwAAN7YvVhXKfOwMDFO/K1gOgAAAAAAAAAAAAAAgPc3AACA7J/rpQUA3ti9qFcp/bAyME/ub2A6AAAA" +
        "gAADAAAAAAAAsD2ZAAAQ60+jA4ACYALe2L2oVyn9sDYwTu5vYDoAAAAAYAAAAAAAAAC+PgAAgMUrsREAdADe2L1YNynzFm3CzK0K" +
        "pgMAAAAAAAAAAAAAAIjqBQAAiGMX0gUA3ti9WFcp87A2MU78mWA6AAAAAAAAAAAAAACA908BAAK0jSd8AQDe2L1YNynzZmnCyf0J" +
        "pgMAAAAABgAAAAAAAGDOPAEAwHlqpT4A0AHe2L1YVynziDQxdvzZwHQAAAAAAAAAAAAAAADPnQEAQEW74h0A3ti9WFcp82Fhwom/" +
        "E0wHAAAAAAwAAAAAAADAcycAAFBplOINAEwA3ti9WFcp8xZlwo4/E0wHAAAAAAAAAAAAAAAwZxYAAGDuWtMPAN7Yvag3Kf0WacDM" +
        "/QmmAwAAAAAAAAAAAAAAeP80AABoby2WBADe2L1YVynziDYxdm5VMB0AAABAgAEAAAAAAADI6icAAMjmfNQBQAEwAR7ZvWUu/3uJ" +
        "XzfmCR+QEgAAAIAAJQAAAAAAAIDnBoSRUaPq4jhekbL2rEzTNCsAtPTzMn/dwrUAvgadNvnuRbd43dgH2Ow8Y1+9mkESFAJgAAAA" +
        "9VY/vu8lqazf931vv/32229/+/b23d3d3d3dXevj4+Pj4+Pj4+Pj4+Pj4+Pj4+Pj4+Pj4+Pj4+Pj4+Pj4+Pj4+Pj4+Pj4+NDAACn" +
        "n8MyyzovL+uSQlteXl5eTp6XlxXnMAY4HewYkAU=" +
        ""

    private lateinit var dir: File
    @Before fun setUp() { dir = File.createTempFile("ogg", "").also { it.delete(); it.mkdirs() } }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun file(name: String, b64: String) = File(dir, name).also { it.writeBytes(Base64.getDecoder().decode(b64)) }

    /** Every page has a good checksum and consecutive numbers; returns the audio bytes (all pages after the headers). */
    private fun check(f: File): List<ByteArray> {
        val pages = OggTags.pages(f)!!
        pages.forEachIndexed { i, p ->
            val b = p.bytes.copyOf()
            val stored = (b[22].toInt() and 255) or (b[23].toInt() and 255 shl 8) or (b[24].toInt() and 255 shl 16) or (b[25].toInt() and 255 shl 24)
            for (k in 22..25) b[k] = 0
            assertEquals("checksum of page $i", stored, OggTags.crc(b))
            assertEquals("number of page $i", i, (p.bytes[18].toInt() and 255) or (p.bytes[19].toInt() and 255 shl 8))
        }
        val h = OggTags.header(pages)!!
        return pages.drop(h.pagesUsed).map { it.bytes.copyOfRange(it.dataStart, it.bytes.size) }
    }

    @Test fun theTagsOfOpusAndVorbisAreRead() {
        assertEquals("Old", AudioTags.read(file("a.opus", opusB64))!![MediaTags.Field.TITLE])
        assertEquals("Bob", AudioTags.read(file("a.ogg", vorbisB64))!![MediaTags.Field.ARTIST])
    }

    @Test fun opusTagsAreChangedAndTheRestIsKept() {
        val f = file("a.opus", opusB64)
        val audioBefore = check(f)
        assertTrue(AudioTags.write(f, mapOf(MediaTags.Field.TITLE to "New", MediaTags.Field.ALBUM to "Al\u05d1\u05d5\u05dd")))
        val back = AudioTags.read(f)!!
        assertEquals("New", back[MediaTags.Field.TITLE]); assertEquals("Al\u05d1\u05d5\u05dd", back[MediaTags.Field.ALBUM])
        assertTrue(OggTags.comments(f)!!.second.any { it.equals("genre=Rock", ignoreCase = true) })
        val audioAfter = check(f)
        assertEquals(audioBefore.size, audioAfter.size)
        audioBefore.indices.forEach { assertTrue(audioBefore[it].contentEquals(audioAfter[it])) }
        assertTrue(File(dir, "a (original).opus").exists())
    }

    @Test fun vorbisKeepsItsSetupHeaderAndAudio() {
        val f = file("a.ogg", vorbisB64)
        val audioBefore = check(f)
        val setupBefore = OggTags.header(OggTags.pages(f)!!)!!.packets[2]
        assertTrue(AudioTags.write(f, mapOf(MediaTags.Field.TITLE to "T")))
        assertEquals("T", AudioTags.read(f)!![MediaTags.Field.TITLE])
        assertEquals("Bob", AudioTags.read(f)!![MediaTags.Field.ARTIST])
        assertTrue(setupBefore.contentEquals(OggTags.header(OggTags.pages(f)!!)!!.packets[2]))
        val after = check(f)
        assertTrue(audioBefore.indices.all { audioBefore[it].contentEquals(after[it]) })
    }

    @Test fun aVeryLongCommentSpansSeveralPages() {
        val f = file("a.opus", opusB64)
        val long = "x".repeat(70000)
        assertTrue(AudioTags.write(f, mapOf(MediaTags.Field.ALBUM to long)))
        assertEquals(long, AudioTags.read(f)!![MediaTags.Field.ALBUM])
        check(f)
    }

    @Test fun anEmptyValueRemovesTheTag() {
        val f = file("a.opus", opusB64)
        assertTrue(AudioTags.write(f, mapOf(MediaTags.Field.TITLE to "")))
        assertEquals("", AudioTags.read(f)!![MediaTags.Field.TITLE])
    }

    @Test fun otherFilesAreRefused() {
        val f = File(dir, "x.ogg").also { it.writeText("not an ogg file") }
        assertFalse(AudioTags.write(f, mapOf(MediaTags.Field.TITLE to "T")))
        assertEquals(null, AudioTags.read(f))
    }
}
